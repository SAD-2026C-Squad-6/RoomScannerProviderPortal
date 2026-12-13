package shrinejar.roomscanner_accountservice.account;

/** Which of the two login identifiers already belong to an account. */
record AccountIdentifierUsage(boolean emailTaken, boolean phoneTaken) {}
