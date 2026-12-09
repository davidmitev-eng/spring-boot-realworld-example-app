package io.spring.core.user;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class UserTest {

  @Test
  public void should_update_only_non_empty_fields() {
    User user = new User("a@b.com", "alice", "pwd", "bio", "img");

    user.update("", null, "", null, "");

    Assertions.assertEquals("a@b.com", user.getEmail());
    Assertions.assertEquals("alice", user.getUsername());
    Assertions.assertEquals("pwd", user.getPassword());
    Assertions.assertEquals("bio", user.getBio());
    Assertions.assertEquals("img", user.getImage());

    user.update("c@d.com", "bob", "new", "new bio", "new img");

    Assertions.assertEquals("c@d.com", user.getEmail());
    Assertions.assertEquals("bob", user.getUsername());
    Assertions.assertEquals("new", user.getPassword());
    Assertions.assertEquals("new bio", user.getBio());
    Assertions.assertEquals("new img", user.getImage());
  }

  @Test
  public void should_compare_users_by_id() {
    User user = new User("a@b.com", "alice", "pwd", "", "");
    User sameDataOtherId = new User("a@b.com", "alice", "pwd", "", "");

    Assertions.assertEquals(user, user);
    Assertions.assertNotEquals(user, sameDataOtherId);
    Assertions.assertNotEquals(user.getId(), sameDataOtherId.getId());
  }
}
