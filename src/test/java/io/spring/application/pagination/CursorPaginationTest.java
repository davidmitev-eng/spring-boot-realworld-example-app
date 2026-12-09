package io.spring.application.pagination;

import io.spring.application.CursorPageParameter;
import io.spring.application.CursorPager;
import io.spring.application.CursorPager.Direction;
import io.spring.application.DateTimeCursor;
import io.spring.application.Node;
import io.spring.application.PageCursor;
import java.util.Arrays;
import java.util.Collections;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class CursorPaginationTest {

  @Test
  public void should_clamp_page_limit() {
    Assertions.assertEquals(
        1000, new CursorPageParameter<DateTime>(null, 5000, Direction.NEXT).getLimit());
    Assertions.assertEquals(
        20, new CursorPageParameter<DateTime>(null, 0, Direction.NEXT).getLimit());
    Assertions.assertEquals(
        20, new CursorPageParameter<DateTime>(null, -3, Direction.NEXT).getLimit());

    CursorPageParameter<DateTime> page = new CursorPageParameter<>(null, 10, Direction.PREV);
    Assertions.assertEquals(10, page.getLimit());
    Assertions.assertEquals(11, page.getQueryLimit());
    Assertions.assertFalse(page.isNext());
    Assertions.assertTrue(new CursorPageParameter<DateTime>(null, 10, Direction.NEXT).isNext());
  }

  @Test
  public void should_round_trip_date_time_cursor() {
    DateTime now = new DateTime(1_600_000_000_000L, DateTimeZone.UTC);
    DateTimeCursor cursor = new DateTimeCursor(now);

    Assertions.assertEquals("1600000000000", cursor.toString());
    Assertions.assertEquals(now, DateTimeCursor.parse(cursor.toString()));
    Assertions.assertNull(DateTimeCursor.parse(null));
  }

  @Test
  public void should_use_data_as_default_cursor_string() {
    PageCursor<String> cursor = new PageCursor<String>("abc") {};
    Assertions.assertEquals("abc", cursor.toString());
  }

  @Test
  public void should_expose_paging_state_for_each_direction() {
    Node first = () -> new DateTimeCursor(new DateTime(1L));
    Node last = () -> new DateTimeCursor(new DateTime(2L));

    CursorPager<Node> forward = new CursorPager<>(Arrays.asList(first, last), Direction.NEXT, true);
    Assertions.assertTrue(forward.hasNext());
    Assertions.assertFalse(forward.hasPrevious());
    Assertions.assertEquals("1", forward.getStartCursor().toString());
    Assertions.assertEquals("2", forward.getEndCursor().toString());

    CursorPager<Node> backward = new CursorPager<>(Arrays.asList(first), Direction.PREV, true);
    Assertions.assertFalse(backward.hasNext());
    Assertions.assertTrue(backward.hasPrevious());

    CursorPager<Node> empty = new CursorPager<>(Collections.emptyList(), Direction.NEXT, false);
    Assertions.assertNull(empty.getStartCursor());
    Assertions.assertNull(empty.getEndCursor());
  }
}
