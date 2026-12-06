package dev.tylermartin.nmf;

import static org.assertj.core.api.Assertions.assertThat;

import dev.tylermartin.nmf.access.AccessService;
import dev.tylermartin.nmf.limits.Limit;
import dev.tylermartin.nmf.limits.UsageLimits;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Two requests at once, against the real advisory locks. */
class ConcurrencyTest extends IntegrationTest {

	@Autowired
	UsageLimits limits;

	@Autowired
	AccessService access;

	@Test
	void simultaneousFollowsCannotBothTakeTheLastOne() throws Exception {
		long userId = userId(USER_SUB);
		limits.setOverride(userId, Limit.ARTIST_FOLLOW.key(), false, 1, userId(ADMIN_SUB));

		int callers = 8;
		List<Boolean> results = race(callers, () -> {
			try {
				limits.consume(userId, false, Limit.ARTIST_FOLLOW);
				return true;
			}
			catch (ResponseStatusException e) {
				assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
				return false;
			}
		});

		assertThat(results.stream().filter(won -> won).count()).isOne();
		assertThat(jdbc.sql("SELECT count(*) FROM usage_events WHERE user_id = :id AND limit_key = :key")
			.param("id", userId)
			.param("key", Limit.ARTIST_FOLLOW.key())
			.query(Integer.class)
			.single()).isEqualTo(1);
	}

	@Test
	void simultaneousApprovalsCannotBothTakeTheLastSpotifySlot() throws Exception {
		long adminId = userId(ADMIN_SUB);
		for (int i = 0; i < 4; i++) {
			insertRequest(insertUser("approved-" + i), "APPROVED");
		}
		long first = insertRequest(insertUser("pending-a"), "PENDING");
		long second = insertRequest(insertUser("pending-b"), "PENDING");

		List<Boolean> results = race(2, () -> {
			try {
				access.approve(Thread.currentThread().getName().endsWith("0") ? first : second, adminId);
				return true;
			}
			catch (ResponseStatusException e) {
				assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
				return false;
			}
		});

		assertThat(results.stream().filter(won -> won).count()).isOne();
		assertThat(jdbc.sql("SELECT count(*) FROM access_requests WHERE status = 'APPROVED'").query(Integer.class)
			.single()).isEqualTo(5);
	}

	/**
	 * The thread name ends with its index, so a two-caller race can tell the tasks apart. Every task waits on the
	 * barrier, then runs.
	 */
	private List<Boolean> race(int callers, java.util.concurrent.Callable<Boolean> task) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(callers);
		try {
			CyclicBarrier barrier = new CyclicBarrier(callers);
			List<Future<Boolean>> futures = new ArrayList<>();
			for (int i = 0; i < callers; i++) {
				int index = i;
				futures.add(pool.submit(() -> {
					Thread.currentThread().setName("race-" + index);
					barrier.await(5, TimeUnit.SECONDS);
					return task.call();
				}));
			}
			List<Boolean> results = new ArrayList<>();
			for (Future<Boolean> future : futures) {
				results.add(future.get(15, TimeUnit.SECONDS));
			}
			return results;
		}
		finally {
			pool.shutdownNow();
		}
	}

	private long insertUser(String name) {
		jdbc.sql("INSERT INTO users (auth0_sub, email) VALUES (:sub, :email)")
			.param("sub", "auth0|" + name)
			.param("email", name + "@test.invalid")
			.update();
		return jdbc.sql("SELECT id FROM users WHERE auth0_sub = :sub")
			.param("sub", "auth0|" + name)
			.query(Long.class)
			.single();
	}

	private long insertRequest(long userId, String status) {
		return jdbc.sql("INSERT INTO access_requests (user_id, status) VALUES (:user, :status) RETURNING id")
			.param("user", userId)
			.param("status", status)
			.query(Long.class)
			.single();
	}

}
