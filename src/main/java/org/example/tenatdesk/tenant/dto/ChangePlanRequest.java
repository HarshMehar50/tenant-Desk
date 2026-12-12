package org.example.tenatdesk.tenant.dto;

import jakarta.validation.constraints.NotNull;
import org.example.tenatdesk.tenant.TenantPlan;

public record ChangePlanRequest(@NotNull TenantPlan plan) {
}
