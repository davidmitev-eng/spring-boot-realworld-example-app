package io.spring.core.service;

import io.spring.core.article.Article;
import io.spring.core.comment.Comment;
import io.spring.core.user.User;
import java.util.Collections;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class AuthorizationServiceTest {
  private final User author = new User("author@b.com", "author", "pwd", "", "");
  private final User commenter = new User("commenter@b.com", "commenter", "pwd", "", "");
  private final User stranger = new User("stranger@b.com", "stranger", "pwd", "", "");
  private final Article article =
      new Article("title", "desc", "body", Collections.emptyList(), author.getId());
  private final Comment comment = new Comment("body", commenter.getId(), article.getId());

  @Test
  public void only_author_can_write_article() {
    Assertions.assertTrue(AuthorizationService.canWriteArticle(author, article));
    Assertions.assertFalse(AuthorizationService.canWriteArticle(stranger, article));
  }

  @Test
  public void article_author_and_comment_author_can_write_comment() {
    Assertions.assertTrue(AuthorizationService.canWriteComment(author, article, comment));
    Assertions.assertTrue(AuthorizationService.canWriteComment(commenter, article, comment));
    Assertions.assertFalse(AuthorizationService.canWriteComment(stranger, article, comment));
  }
}
