package com.event.backend.modules.auth.dto;

public record TokenResponse(String accessToken, AccountResponse account) {
}
