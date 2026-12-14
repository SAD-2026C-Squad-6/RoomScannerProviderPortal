package shrinejar.roomscanner_accountservice.account.model;

import java.util.UUID;

/** A row of the account_directory table. */
public record AccountDirectoryEntryModel(
    UUID id,
    String email,
    String phoneDialCode,
    String phoneNumber,
    short shardId,
    String googleSubject) {}
