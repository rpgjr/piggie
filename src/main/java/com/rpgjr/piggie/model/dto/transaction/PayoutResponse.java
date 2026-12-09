package com.rpgjr.piggie.model.dto.transaction;

import java.math.BigDecimal;

public record PayoutResponse(Long id, Long userId, String name, BigDecimal amount) {
}
