package shrinejar.roomscanner_accountservice.account;

/** Which of an account's unique identifiers already belong to an account. */
record AccountIdentifierUsage(boolean emailTaken, boolean phoneTaken, boolean googleSubjectTaken) {}
