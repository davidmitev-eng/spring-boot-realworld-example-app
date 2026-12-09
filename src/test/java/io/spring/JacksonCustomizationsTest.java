package io.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class JacksonCustomizationsTest {
  private final ObjectMapper mapper =
      new ObjectMapper().registerModule(new JacksonCustomizations().realWorldModules());

  @Test
  public void should_serialize_date_time_as_iso_utc() throws Exception {
    DateTime dateTime = new DateTime(2020, 1, 2, 3, 4, 5, 6, DateTimeZone.forOffsetHours(2));
    Assertions.assertEquals("\"2020-01-02T01:04:05.006Z\"", mapper.writeValueAsString(dateTime));
  }

  @Test
  public void should_serialize_null_date_time() throws Exception {
    Assertions.assertEquals(
        "{\"at\":null}", mapper.writeValueAsString(Collections.singletonMap("at", null)));
  }
}
