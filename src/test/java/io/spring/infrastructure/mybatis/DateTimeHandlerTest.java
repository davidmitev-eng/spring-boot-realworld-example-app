package io.spring.infrastructure.mybatis;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.Calendar;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DateTimeHandlerTest {
  private final DateTimeHandler handler = new DateTimeHandler();
  private final DateTime dateTime = new DateTime(1_600_000_000_000L);

  @Test
  public void should_set_timestamp_parameter() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);
    handler.setParameter(ps, 1, dateTime, null);
    verify(ps).setTimestamp(eq(1), eq(new Timestamp(dateTime.getMillis())), any(Calendar.class));
  }

  @Test
  public void should_set_null_parameter() throws Exception {
    PreparedStatement ps = mock(PreparedStatement.class);
    handler.setParameter(ps, 2, null, null);
    verify(ps).setTimestamp(eq(2), isNull(), any(Calendar.class));
  }

  @Test
  public void should_read_result_set_by_column_name_and_index() throws Exception {
    ResultSet rs = mock(ResultSet.class);
    when(rs.getTimestamp(eq("created_at"), any(Calendar.class)))
        .thenReturn(new Timestamp(dateTime.getMillis()));
    when(rs.getTimestamp(eq(1), any(Calendar.class)))
        .thenReturn(new Timestamp(dateTime.getMillis()));

    Assertions.assertEquals(dateTime, handler.getResult(rs, "created_at"));
    Assertions.assertEquals(dateTime, handler.getResult(rs, 1));
    Assertions.assertNull(handler.getResult(rs, "missing"));
    Assertions.assertNull(handler.getResult(rs, 2));
  }

  @Test
  public void should_read_callable_statement() throws Exception {
    CallableStatement cs = mock(CallableStatement.class);
    when(cs.getTimestamp(eq(1), any(Calendar.class)))
        .thenReturn(new Timestamp(dateTime.getMillis()));

    Assertions.assertEquals(dateTime, handler.getResult(cs, 1));
    Assertions.assertNull(handler.getResult(cs, 2));
  }
}
