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

import com.example.chat.constants.ApiPathConstants;
import com.example.chat.constants.EnvironmentConstants;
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
@RequestMapping(ApiPathConstants.ADMIN_AUTH)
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
        String email = body.get("email");
        String password = body.get("password");
        String username = body.get("username");
        String firstName = body.get("firstName");
        String lastName = body.get("lastName");

        if (email == null || password == null || username == null || firstName == null || lastName == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("BAD_REQUEST", "email, password, username, firstName, and lastName are required"));
        }

        if (email.isBlank() || password.isBlank() || username.isBlank() || firstName.isBlank() || lastName.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("BAD_REQUEST", "All fields are required and cannot be blank"));
        }

        try {
            // Check if email already exists in our DB
            if (userService.findByEmail(email).isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(err("EMAIL_EXISTS", "This email account already exists"));
            }

            // Check if username already exists in our DB
            if (userService.findByUsername(username).isPresent()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(err("USERNAME_EXISTS", "This username is already taken"));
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
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(err("EMAIL_EXISTS", "This email account already exists"));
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
                        "email", email,
                        "password", password,
                        "returnSecureToken", true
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
                        String idToken = (String) respJson.get("idToken");
                        String refreshToken = (String) respJson.get("refreshToken");
                        String expiresIn = respJson.get("expiresIn") != null ? respJson.get("expiresIn").toString() : null;
                        return ResponseEntity.ok(Map.of("idToken", idToken, "refreshToken", refreshToken, "expiresIn", expiresIn, "user", user));
                    }
                } catch (Exception ignore) {
                    // fallback to returning customToken below
                }
            }

            // fallback: return custom token if sign-in via REST failed or API key missing
            return ResponseEntity.ok(Map.of("customToken", customToken, "user", user));
        } catch (FirebaseAuthException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("FIREBASE_ERROR", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");

        if (username == null || password == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("BAD_REQUEST", "username and password are required"));
        }

        if (username.isBlank() || password.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("BAD_REQUEST", "username and password cannot be blank"));
        }

        // Find user by username to get email for Firebase authentication
        User user = userService.findByUsername(username)
                .orElse(null);
        
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err("INVALID_CREDENTIALS", "Invalid username or password"));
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
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", "FIREBASE_WEB_API_KEY not configured on server"));
        }

        try {
            String url = FirebaseConstants.PASSWORD_SIGN_IN_URL + apiKey;
            Map<String, Object> payload = Map.of(
                "email", email,
                "password", password,
                "returnSecureToken", true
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
                    if (jb.containsKey("error")) msg = jb.get("error").toString();
                    else if (jb.containsKey("error_description")) msg = jb.get("error_description").toString();
                } catch (Exception ignore) {
                    msg = respBody;
                }
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err("INVALID_CREDENTIALS", msg));
            }

            Map<String, Object> respJson = mapper.readValue(resp.body(), Map.class);
            String idToken = (String) respJson.get("idToken");
            String refreshToken = (String) respJson.get("refreshToken");
            String localId = (String) respJson.get("localId");
            Object expiresInObj = respJson.get("expiresIn");
            String expiresIn = expiresInObj != null ? expiresInObj.toString() : null;

            return ResponseEntity.ok(Map.of(
                "idToken", idToken,
                "refreshToken", refreshToken,
                "expiresIn", expiresIn,
                "user", user
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", "Login error: " + e.getMessage()));
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@RequestBody Map<String, String> body) {
        String refreshToken = body.get("refreshToken");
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
                try {
                    Map<String, Object> jb = mapper.readValue(respBody, Map.class);
                    if (jb.containsKey("error")) msg = jb.get("error").toString();
                } catch (Exception ignore) {
                    msg = respBody;
                }
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err("REFRESH_FAILED", msg));
            }

            Map<String, Object> tokenResp = mapper.readValue(resp.body(), Map.class);
            String idToken = (String) tokenResp.get("id_token");
            String newRefreshToken = (String) tokenResp.get("refresh_token");
            Object expiresInObj = tokenResp.get("expires_in");
            String expiresIn = expiresInObj != null ? expiresInObj.toString() : null;
            String uid = (String) tokenResp.get("user_id");

            User user = null;
            if (uid != null) {
                // ensure user exists locally (email unknown here)
                user = userService.createIfNotExists(uid, null, uid, null, null);
            }

            return ResponseEntity.ok(Map.of(
                "idToken", idToken,
                "refreshToken", newRefreshToken,
                "expiresIn", expiresIn,
                "user", user
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", "Refresh error: " + e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestHeader(value = HttpConstants.AUTHORIZATION_HEADER, required = false) String authHeader, @RequestBody(required = false) Map<String, String> body) {
        // Allow logout by providing either a valid idToken in Authorization header or a refreshToken in body.
        String refreshToken = body != null ? body.get("refreshToken") : null;

        // If authHeader present, try to decode idToken to get uid and revoke refresh tokens.
        if (authHeader != null && authHeader.startsWith(HttpConstants.BEARER_PREFIX)) {
            String idToken = authHeader.substring(HttpConstants.BEARER_PREFIX.length());
            try {
                com.google.firebase.auth.FirebaseToken decoded = FirebaseAuth.getInstance().verifyIdToken(idToken);
                String uid = decoded.getUid();
                FirebaseAuth.getInstance().revokeRefreshTokens(uid);
                return ResponseEntity.ok(Map.of(ResponseFieldConstants.OK, true));
            } catch (FirebaseAuthException fae) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err("INVALID_TOKEN", "Invalid idToken provided"));
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", "Logout error: " + e.getMessage()));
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
                String uid = (String) tokenResp.get("user_id");
                if (uid != null) {
                    FirebaseAuth.getInstance().revokeRefreshTokens(uid);
                    return ResponseEntity.ok(Map.of(ResponseFieldConstants.OK, true));
                }
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("INVALID_REFRESH_TOKEN", "Could not resolve user for refresh token"));
            } catch (Exception e) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(err("SERVER_ERROR", "Logout error: " + e.getMessage()));
            }
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err("NO_TOKEN", "No idToken or refreshToken provided"));
    }
}
