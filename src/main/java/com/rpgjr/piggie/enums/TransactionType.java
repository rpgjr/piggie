package com.rpgjr.piggie.enums;

/** Only INCOME and EXPENSE are used so far. TRANSFER and REIMBURSEMENT come with accounts and shared pools. */
public enum TransactionType {
    INCOME,
    EXPENSE,
    TRANSFER,
    REIMBURSEMENT
}
