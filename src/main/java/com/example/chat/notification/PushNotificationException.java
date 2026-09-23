package com.example.chat.notification;

public class PushNotificationException extends RuntimeException {

    private final boolean invalidToken;

    public PushNotificationException(String message, Throwable cause, boolean invalidToken) {
        super(message, cause);
        this.invalidToken = invalidToken;
    }

    public boolean isInvalidToken() {
        return invalidToken;
    }
}
