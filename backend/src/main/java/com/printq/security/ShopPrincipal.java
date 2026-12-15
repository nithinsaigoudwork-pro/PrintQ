package com.printq.security;

import java.util.UUID;

public record ShopPrincipal(UUID shopId, String email) {
}
