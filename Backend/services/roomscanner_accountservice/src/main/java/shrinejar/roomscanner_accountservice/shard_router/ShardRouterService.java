package shrinejar.roomscanner_accountservice.shard_router;

import org.springframework.stereotype.Service;

@Service
class ShardRouterService implements ShardRouterExternalApi {

    @Override
    public short getDestinationShard(String country) {
        // Shard 0 holds every country that does not have a dedicated shard
        if ("VN".equals(country)) {
            return 1;
        }
        if ("AU".equals(country)) {
            return 2;
        }
        return 0;
    }
}
