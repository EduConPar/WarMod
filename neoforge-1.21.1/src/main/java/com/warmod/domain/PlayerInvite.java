package com.warmod.domain;

import java.util.UUID;

public record PlayerInvite(UUID player, String zoneId, long createdAt) {
}
