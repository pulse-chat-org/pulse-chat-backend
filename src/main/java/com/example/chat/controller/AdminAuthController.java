package com.example.chat.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.chat.constants.AuthFieldConstants;
import com.example.chat.constants.EnvironmentConstants;
import com.example.chat.constants.ErrorCodeConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.constants.HttpConstants;
import com.example.chat.constants.ResponseFieldConstants;
import com.example.chat.model.User;
import com.example.chat.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import com.google.firebase.auth.UserRecord.CreateRequest;

import io.github.cdimascio.dotenv.Dotenv;

@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private final UserService userService;

    public AdminAuthController(UserService userService) {
        this.userService = userService;
    }

    private final ObjectMapper mapper = new ObjectMapper();
    private Map<String, String> err(String code, String text) {
        return Map.of(ResponseFieldConstants.ERROR_CODE, code, ResponseFieldConstants.ERROR_TEXT, text);
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body) {
        String email = body.get(AuthFieldConstants.EMAIL);
        String password = body.get(AuthFieldConstants.PASSWORD);
        String username = body.get(AuthFieldConstants.USERNAME);
        String firstName = body.get(AuthFieldConstants.FIRST_NAME);
        String lastName = body.get(AuthFieldConstants.LAST_NAME);

        if (email == null || password == null || username == null || firstName == null || lastName == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err(
                    ErrorCodeConstants.BAD_REQUEST,
                    "email, password, username, firstName, and lastName are required"));
        }

        if (email.isBlank() || password.isBlank() || username.isBlank() || firstName.isBlank() || lastName.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err(
                    ErrorCodeConstants.BAD_REQUEST,
                    "All fields are required and cannot be blank"));
        }

        try {
            // Check if email already exists in our DB
            if (userService.findByEmail(email).isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(err(
                        ErrorCodeConstants.EMAIL_EXISTS,
                        "This email account already exists"));
            }

            // Check if username already exists in our DB
            if (userService.findByUsername(username).isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(err(
                        ErrorCodeConstants.USERNAME_EXISTS,
                        "This username is already taken"));
            }

            CreateRequest createReq = new CreateRequest()
                .setEmail(email)
                .setPassword(password);

            UserRecord record;
            try {
                record = FirebaseAuth.getInstance().createUser(createReq);
            } catch (FirebaseAuthException fae) {
                // If the user already exists in Firebase, try to fetch it by email and continue.
                try {
                    record = FirebaseAuth.getInstance().getUserByEmail(email);
                    // user exists in Firebase but not in our DB — return EMAIL_EXISTS for idempotency
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(err(
                            ErrorCodeConstants.EMAIL_EXISTS,
                            "This email account already exists"));
                } catch (FirebaseAuthException e2) {
                    // rethrow original exception if we can't recover
                    throw fae;
                }
            }

            String uid = record.getUid();

            // persist in local DB (idempotent)
            User user = userService.createIfNotExists(uid, email, username, firstName, lastName);

            // create custom token for client to sign in with
            String customToken = FirebaseAuth.getInstance().createCustomToken(uid);

            // Try to sign in the newly created user (so lastSignInTime is recorded in Firebase)
            String apiKey = System.getenv(EnvironmentConstants.FIREBASE_WEB_API_KEY);
            if (apiKey == null || apiKey.isBlank()) {
                try {
                    Dotenv dotenv = Dotenv.configure().directory(EnvironmentConstants.RESOURCES_DIRECTORY).filename(EnvironmentConstants.ENV_FILENAME).load();
                    apiKey = dotenv.get(EnvironmentConstants.FIREBASE_WEB_API_KEY);
                } catch (Exception ignored) {
                }
            }

            if (apiKey != null && !apiKey.isBlank()) {
                try {
                    String url = FirebaseConstants.PASSWORD_SIGN_IN_URL + apiKey;
                    Map<String, Object> payload = Map.of(
                        AuthFieldConstants.EMAIL, email,
                        AuthFieldConstants.PASSWORD, password,
                        AuthFieldConstants.RETURN_SECURE_TOKEN, true
                    );

                    String requestBody = mapper.writeValueAsString(payload);
                    HttpClient client = HttpClient.newHttpClient();
                    HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(java.time.Duration.ofSeconds(FirebaseConstants.REST_TIMEOUT_SECONDS))
                        .header(HttpConstants.CONTENT_TYPE_HEADER, HttpConstants.JSON_CONTENT_TYPE)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                    HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
                    if (resp.statusCode() == HttpConstants.OK_STATUS) {
                        Map<String, Object> respJson = mapper.readValue(resp.body(), Map.class);
                        String idToken = (String) respJson.get(AuthFieldConstants.ID_TOKEN);
                        String refreshToken = (String) respJson.get(AuthFieldConstants.REFRESH_TOKEN);
                        String expiresIn = respJson.get(AuthFieldConstants.EXPIRES_IN) != null
                                ? respJson.get(AuthFieldConstants.EXPIRES_IN).toString()
                                : null;
                        return ResponseEntity.ok(Map.of(
                                AuthFieldConstants.ID_TOKEN, idToken,
                                AuthFieldConstants.REFRESH_TOKEN, refreshToken,
                                AuthFieldConstants.EXPIRES_IN, expiresIn,
                                AuthFieldConstants.USER, user));
                    }
                } catch (Exception ignore) {
                    // fallback to returning customToken below
                }
            }

            // fallback: return custom token if sign-in via REST failed or API key missing
            return ResponseEntity.ok(Map.of(
                    AuthFieldConstants.CUSTOM_TOKEN, customToken,
                    AuthFieldConstants.USER, user));
        } catch (FirebaseAuthException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(err(ErrorCodeConstants.FIREBASE_ERROR, e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(err(ErrorCodeConstants.SERVER_ERROR, e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String username = body.get(AuthFieldConstants.USERNAME);
        String password = body.get(AuthFieldConstants.PASSWORD);

        if (username == null || password == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err(
                    ErrorCodeConstants.BAD_REQUEST,
                    "username and password are required"));
        }

        if (username.isBlank() || password.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err(
                    ErrorCodeConstants.BAD_REQUEST,
                    "username and password cannot be blank"));
        }

        // Find user by username to get email for Firebase authentication
        User user = userService.findByUsername(username)
                .orElse(null);
        
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err(
                    ErrorCodeConstants.INVALID_CREDENTIALS,
                    ErrorMessageConstants.INVALID_CREDENTIALS));
        }

        String email = user.getEmail();

        String apiKey = System.getenv(EnvironmentConstants.FIREBASE_WEB_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            // Try loading from resources/.env for local dev
            try {
                Dotenv dotenv = Dotenv.configure().directory(EnvironmentConstants.RESOURCES_DIRECTORY).filename(EnvironmentConstants.ENV_FILENAME).load();
                apiKey = dotenv.get(EnvironmentConstants.FIREBASE_WEB_API_KEY);
            } catch (Exception ignored) {
            }
        }

        if (apiKey == null || apiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err(
                    ErrorCodeConstants.SERVER_ERROR,
                    ErrorMessageConstants.FIREBASE_API_KEY_NOT_CONFIGURED));
        }

        try {
            String url = FirebaseConstants.PASSWORD_SIGN_IN_URL + apiKey;
            Map<String, Object> payload = Map.of(
                AuthFieldConstants.EMAIL, email,
                AuthFieldConstants.PASSWORD, password,
                AuthFieldConstants.RETURN_SECURE_TOKEN, true
            );

            String requestBody = mapper.writeValueAsString(payload);

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(FirebaseConstants.REST_TIMEOUT_SECONDS))
                .header(HttpConstants.CONTENT_TYPE_HEADER, HttpConstants.JSON_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());

            if (resp.statusCode() != HttpConstants.OK_STATUS) {
                // try to extract useful error
                String respBody = resp.body();
                String msg = "Invalid credentials";
                try {
                    Map<String, Object> jb = mapper.readValue(respBody, Map.class);
                    if (jb.containsKey(AuthFieldConstants.ERROR)) {
                        msg = jb.get(AuthFieldConstants.ERROR).toString();
                    } else if (jb.containsKey(AuthFieldConstants.ERROR_DESCRIPTION)) {
                        msg = jb.get(AuthFieldConstants.ERROR_DESCRIPTION).toString();
                    }
                } catch (Exception ignore) {
                    msg = respBody;
                }
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(err(ErrorCodeConstants.INVALID_CREDENTIALS, msg));
            }

            Map<String, Object> respJson = mapper.readValue(resp.body(), Map.class);
            String idToken = (String) respJson.get(AuthFieldConstants.ID_TOKEN);
            String refreshToken = (String) respJson.get(AuthFieldConstants.REFRESH_TOKEN);
            String localId = (String) respJson.get(AuthFieldConstants.LOCAL_ID);
            Object expiresInObj = respJson.get(AuthFieldConstants.EXPIRES_IN);
            String expiresIn = expiresInObj != null ? expiresInObj.toString() : null;

            return ResponseEntity.ok(Map.of(
                AuthFieldConstants.ID_TOKEN, idToken,
                AuthFieldConstants.REFRESH_TOKEN, refreshToken,
                AuthFieldConstants.EXPIRES_IN, expiresIn,
                AuthFieldConstants.USER, user
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err(
                    ErrorCodeConstants.SERVER_ERROR,
                    "Login error: " + e.getMessage()));
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@RequestBody Map<String, String> body) {
        String refreshToken = body.get(AuthFieldConstants.REFRESH_TOKEN);
        if (refreshToken == null || refreshToken.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("NO_REFRESH_TOKEN", "Missing refreshToken"));
        }

        String apiKey = System.getenv(EnvironmentConstants.FIREBASE_WEB_API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            try {
                io.github.cdimascio.dotenv.Dotenv dotenv = io.github.cdimascio.dotenv.Dotenv.configure().directory(EnvironmentConstants.RESOURCES_DIRECTORY).filename(EnvironmentConstants.ENV_FILENAME).load();
                apiKey = dotenv.get(EnvironmentConstants.FIREBASE_WEB_API_KEY);
            } catch (Exception ignored) {
            }
        }

        if (apiKey == null || apiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("NO_API_KEY", "FIREBASE_WEB_API_KEY not configured"));
        }

        try {
            String url = FirebaseConstants.REFRESH_TOKEN_URL + apiKey;
            String form = "grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(refreshToken, java.nio.charset.StandardCharsets.UTF_8);

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(FirebaseConstants.REST_TIMEOUT_SECONDS))
                .header(HttpConstants.CONTENT_TYPE_HEADER, HttpConstants.FORM_URLENCODED_CONTENT_TYPE)
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != HttpConstants.OK_STATUS) {
                String respBody = resp.body();
                String msg = "Failed to refresh token";
                if (HttpStatus.valueOf(resp.statusCode()).is5xxServerError()
                        || resp.statusCode() == HttpStatus.TOO_MANY_REQUESTS.value()) {
                    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                            .body(err(ErrorCodeConstants.REFRESH_FAILED, ErrorMessageConstants.REFRESH_UNAVAILABLE));
                }
                try {
                    Map<String, Object> jb = mapper.readValue(respBody, Map.class);
                    if (jb.containsKey(AuthFieldConstants.ERROR)) {
                        msg = jb.get(AuthFieldConstants.ERROR).toString();
                    }
                } catch (Exception ignore) {
                    msg = respBody;
                }
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(err(ErrorCodeConstants.REFRESH_FAILED, msg));
            }

            Map<String, Object> tokenResp = mapper.readValue(resp.body(), Map.class);
            String idToken = (String) tokenResp.get(AuthFieldConstants.SNAKE_CASE_ID_TOKEN);
            String newRefreshToken = (String) tokenResp.get(AuthFieldConstants.SNAKE_CASE_REFRESH_TOKEN);
            Object expiresInObj = tokenResp.get(AuthFieldConstants.SNAKE_CASE_EXPIRES_IN);
            String expiresIn = expiresInObj != null ? expiresInObj.toString() : null;
            String uid = (String) tokenResp.get(AuthFieldConstants.SNAKE_CASE_USER_ID);

            User user = null;
            if (uid != null) {
                // ensure user exists locally (email unknown here)
                user = userService.createIfNotExists(uid, null, uid, null, null);
            }

            return ResponseEntity.ok(Map.of(
                AuthFieldConstants.ID_TOKEN, idToken,
                AuthFieldConstants.REFRESH_TOKEN, newRefreshToken,
                AuthFieldConstants.EXPIRES_IN, expiresIn,
                AuthFieldConstants.USER, user
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err(
                    ErrorCodeConstants.SERVER_ERROR,
                    "Refresh error: " + e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestHeader(value = HttpConstants.AUTHORIZATION_HEADER, required = false) String authHeader, @RequestBody(required = false) Map<String, String> body) {
        // Allow logout by providing either a valid idToken in Authorization header or a refreshToken in body.
        String refreshToken = body != null
                ? body.get(AuthFieldConstants.REFRESH_TOKEN)
                : null;

        // If authHeader present, try to decode idToken to get uid and revoke refresh tokens.
        if (authHeader != null && authHeader.startsWith(HttpConstants.BEARER_PREFIX)) {
            String idToken = authHeader.substring(HttpConstants.BEARER_PREFIX.length());
            try {
                com.google.firebase.auth.FirebaseToken decoded = FirebaseAuth.getInstance().verifyIdToken(idToken);
                String uid = decoded.getUid();
                FirebaseAuth.getInstance().revokeRefreshTokens(uid);
                return ResponseEntity.ok(Map.of(ResponseFieldConstants.OK, true));
            } catch (FirebaseAuthException fae) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err(
                        ErrorCodeConstants.INVALID_TOKEN,
                        "Invalid idToken provided"));
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err(
                        ErrorCodeConstants.SERVER_ERROR,
                        "Logout error: " + e.getMessage()));
            }
        }

        // Else if refreshToken provided, try to revoke by exchanging it to uid (via securetoken) then revoke.
        if (refreshToken != null && !refreshToken.isBlank()) {
            String apiKey = System.getenv(EnvironmentConstants.FIREBASE_WEB_API_KEY);
            if (apiKey == null || apiKey.isBlank()) {
                try {
                    io.github.cdimascio.dotenv.Dotenv dotenv = io.github.cdimascio.dotenv.Dotenv.configure().directory(EnvironmentConstants.RESOURCES_DIRECTORY).filename(EnvironmentConstants.ENV_FILENAME).load();
                    apiKey = dotenv.get(EnvironmentConstants.FIREBASE_WEB_API_KEY);
                } catch (Exception ignored) {
                }
            }

            if (apiKey == null || apiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("NO_API_KEY", "FIREBASE_WEB_API_KEY not configured"));
            }

            try {
                String url = FirebaseConstants.REFRESH_TOKEN_URL + apiKey;
                String form = "grant_type=refresh_token&refresh_token=" + java.net.URLEncoder.encode(refreshToken, java.nio.charset.StandardCharsets.UTF_8);
                HttpClient client = HttpClient.newHttpClient();
                HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(FirebaseConstants.REST_TIMEOUT_SECONDS))
                    .header(HttpConstants.CONTENT_TYPE_HEADER, HttpConstants.FORM_URLENCODED_CONTENT_TYPE)
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != HttpConstants.OK_STATUS) {
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("INVALID_REFRESH_TOKEN", "Could not validate refresh token"));
                }

                Map<String, Object> tokenResp = mapper.readValue(resp.body(), Map.class);
                String uid = (String) tokenResp.get(AuthFieldConstants.SNAKE_CASE_USER_ID);
                if (uid != null) {
                    FirebaseAuth.getInstance().revokeRefreshTokens(uid);
                    return ResponseEntity.ok(Map.of(ResponseFieldConstants.OK, true));
                }
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("INVALID_REFRESH_TOKEN", "Could not resolve user for refresh token"));
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err(
                        ErrorCodeConstants.SERVER_ERROR,
                        "Logout error: " + e.getMessage()));
            }
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err(
                ErrorCodeConstants.NO_TOKEN,
                "No idToken or refreshToken provided"));
    }
}
