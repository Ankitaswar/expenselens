package com.expenselens.expense;

/** How an expense entered the system. Stored as text, e.g. 'MANUAL'. */
public enum ExpenseSource {
    MANUAL,   // typed into the form (Phase 1)
    SMS,      // parsed from a bank SMS (Phase 4)
    RECEIPT   // read from a receipt photo (Phase 5)
}
