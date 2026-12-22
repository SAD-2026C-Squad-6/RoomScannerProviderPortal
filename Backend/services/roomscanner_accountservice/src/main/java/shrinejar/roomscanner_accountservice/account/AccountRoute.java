package shrinejar.roomscanner_accountservice.account;

import java.util.UUID;

/** Where an account lives: the account and the shard that holds it. This is what the routing cache stores. */
record AccountRoute(
    UUID accountId,
    short shardId) {}
