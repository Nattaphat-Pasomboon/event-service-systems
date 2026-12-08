package com.event.backend.modules.admin.service;

public record AppealDecidedEvent(String appealCode, String email, String displayName,
                                 boolean accepted, String reason) {
}
