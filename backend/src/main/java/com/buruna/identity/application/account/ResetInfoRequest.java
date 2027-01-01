package com.buruna.identity.application.account;

import jakarta.validation.constraints.NotBlank;

public record ResetInfoRequest(@NotBlank String token) {
}
