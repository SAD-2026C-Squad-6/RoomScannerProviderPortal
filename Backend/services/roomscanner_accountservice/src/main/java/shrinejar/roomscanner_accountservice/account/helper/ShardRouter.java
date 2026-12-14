package shrinejar.roomscanner_accountservice.account.helper;

/** Picks the account shard from the country of residence. */
public final class ShardRouter {

    private ShardRouter() {}

    // Shard 0 holds every country that does not have a dedicated shard
    public static short getDestinationShard(String country) {
        if ("VN".equals(country)) {
            return 1;
        }
        if ("AU".equals(country)) {
            return 2;
        }
        return 0;
    }
}
