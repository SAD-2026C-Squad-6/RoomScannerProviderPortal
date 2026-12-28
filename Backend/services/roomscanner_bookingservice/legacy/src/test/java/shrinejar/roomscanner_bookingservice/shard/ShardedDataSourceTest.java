package shrinejar.roomscanner_bookingservice.shard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class ShardedDataSourceTest {

	DataSource shard0 = mock(DataSource.class);
	DataSource shard1 = mock(DataSource.class);
	Connection c0 = mock(Connection.class);
	Connection c1 = mock(Connection.class);
	ShardedDataSource routing = new ShardedDataSource(List.of(shard0, shard1));

	@Test
	void givesTheConnectionOfTheChosenShard() throws Exception {
		when(shard0.getConnection()).thenReturn(c0);
		when(shard1.getConnection()).thenReturn(c1);

		assertThat(Shards.forProvider("provider-a", () -> connect())).isSameAs(c0);
		assertThat(Shards.forProvider("provider-b", () -> connect())).isSameAs(c1);
	}

	@Test
	void refusesWhenNoShardWasChosen() {
		assertThatThrownBy(() -> routing.getConnection()).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void aDownShardOpensOnlyItsOwnBreaker() throws Exception {
		when(shard0.getConnection()).thenThrow(new SQLTransientConnectionException("Connection is not available, request timed out"));
		when(shard1.getConnection()).thenReturn(c1);

		for (int i = 0; i < 5; i++) {
			assertThatThrownBy(() -> Shards.on(0, () -> connect())).hasCauseInstanceOf(SQLTransientConnectionException.class);
		}
		// open: refused at once, shard 0 is not tried again
		assertThatThrownBy(() -> Shards.on(0, () -> connect())).hasMessageContaining("circuit open");
		verify(shard0, times(5)).getConnection();
		// shard 1's providers carry on
		assertThat(Shards.on(1, () -> connect())).isSameAs(c1);
		assertThat(routing.breaker(1).getState().name()).isEqualTo("CLOSED");
	}

	@Test
	void aTimedJobSkipsADownShardAndRunsTheOther() {
		var ran = new java.util.ArrayList<Integer>();
		Shards.eachShard(LoggerFactory.getLogger(getClass()), "Test job", shard -> {
			if (shard == 0) throw new IllegalStateException("shard 0 down");
			ran.add(shard);
		});
		assertThat(ran).containsExactly(1);
	}

	private Connection connect() {
		try {
			return routing.getConnection();
		} catch (SQLException e) {
			throw new IllegalStateException(e);
		}
	}
}
