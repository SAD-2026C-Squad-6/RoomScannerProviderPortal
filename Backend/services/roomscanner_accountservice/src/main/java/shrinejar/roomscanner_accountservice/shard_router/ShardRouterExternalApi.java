package shrinejar.roomscanner_accountservice.shard_router;

public interface ShardRouterExternalApi {
    short getDestinationShard(String country);
}
