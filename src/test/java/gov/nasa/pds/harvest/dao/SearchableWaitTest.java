package gov.nasa.pds.harvest.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import gov.nasa.pds.harvest.LogCapture;
import gov.nasa.pds.harvest.exception.InvalidPDS4ProductException;


class SearchableWaitTest {
  private static final List<String> IDS = Arrays.asList("a::1.0", "b::1.0");

  private final AtomicInteger pauses = new AtomicInteger();


  private final AtomicLong nanos = new AtomicLong();


  private SearchableWait wait(SearchableWait.IdLookup lookup, long timeoutMillis) {
    return wait(lookup, timeoutMillis, 1000);
  }


  private SearchableWait wait(SearchableWait.IdLookup lookup, long timeoutMillis, long pollMillis) {
    // A pause advances the fake clock by the time slept
    return new SearchableWait(lookup, timeoutMillis, pollMillis, millis -> {
      pauses.incrementAndGet();
      nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
    }, nanos::get);
  }


  @Test
  void doesNotSleepPastTheTimeout() {
    List<Long> slept = new ArrayList<>();
    SearchableWait w = new SearchableWait(ids -> new HashSet<>(ids), 3000, 5000, millis -> {
      slept.add(millis);
      nanos.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
    }, nanos::get);

    assertFalse(w.await(IDS));

    assertEquals(Arrays.asList(3000L), slept);
  }


  @Test
  void slowLookupsCountAgainstTheTimeout() {
    AtomicInteger searches = new AtomicInteger();

    // Each search takes 2 s, the timeout is 3 s: one search, one 1 s pause, then give up
    assertFalse(wait(ids -> {
      searches.incrementAndGet();
      nanos.addAndGet(TimeUnit.SECONDS.toNanos(2));
      return new HashSet<>(ids);
    }, 3000, 5000).await(IDS));

    assertEquals(1, searches.get());
    assertEquals(1, pauses.get());
  }


  @Test
  void returnsAtOnceWhenEverythingIsAlreadySearchable() throws Exception {
    assertTrue(wait(ids -> Collections.emptySet(), 10_000).await(IDS));

    assertEquals(0, pauses.get());
  }


  @Test
  void returnsAtOnceWhenNothingWasWritten() throws Exception {
    assertTrue(wait(ids -> {
      throw new IOException("must not search");
    }, 10_000).await(Collections.emptyList()));
  }


  @Test
  void waitsUntilTheDocumentsAppear() throws Exception {
    AtomicInteger searches = new AtomicInteger();

    boolean found = wait(ids -> searches.incrementAndGet() < 3 ? new HashSet<>(ids) : Collections.emptySet(), 10_000)
        .await(IDS);

    assertTrue(found);
    assertEquals(3, searches.get());
    assertEquals(2, pauses.get());
  }


  @Test
  void givesUpAfterTheTimeout() throws Exception {
    Set<String> missing = new HashSet<>(Arrays.asList("b::1.0"));

    assertFalse(wait(ids -> missing, 3000).await(IDS));

    assertEquals(3, pauses.get());
  }


  @Test
  void keepsTryingWhenTheRegistryIsBrieflyUnavailable() throws Exception {
    AtomicInteger searches = new AtomicInteger();

    boolean found = wait(ids -> {
      if (searches.incrementAndGet() == 1) throw new IOException("connection reset");
      return Collections.emptySet();
    }, 10_000).await(IDS);

    assertTrue(found);
    assertEquals(2, searches.get());
  }


  @Test
  void warnsWithoutFailingAfterTheTimeout() {
    try (LogCapture log = new LogCapture()) {
      assertFalse(wait(ids -> new HashSet<>(ids), 2000).await(IDS));

      assertEquals(1, log.warnings().size(), log.warnings().toString());
      assertEquals(new ArrayList<String>(), log.errors());
    }
  }


  @Test
  void returnsFalseWithAWarningWhenTheRegistryCannotAnswerTheCheck() {
    try (LogCapture log = new LogCapture()) {
      assertFalse(wait(ids -> {
        throw new InvalidPDS4ProductException("not supported");
      }, 10_000).await(IDS));

      assertEquals(1, log.warnings().size(), log.warnings().toString());
    }
    assertEquals(0, pauses.get());
  }


  @Test
  void stopsWhenInterrupted() throws Exception {
    SearchableWait wait = new SearchableWait(ids -> new HashSet<>(ids), 10_000, 1000, millis -> {
      throw new InterruptedException();
    });

    assertFalse(wait.await(IDS));
    assertTrue(Thread.interrupted(), "interrupt flag is kept");
  }
}
