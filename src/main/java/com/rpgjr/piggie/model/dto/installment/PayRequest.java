package com.rpgjr.piggie.model.dto.installment;

import java.time.LocalDate;

/** paidOn can be left out: it is then today. */
public record PayRequest(LocalDate paidOn) {
}
