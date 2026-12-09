package io.spring.application.article;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.user.User;
import java.util.Arrays;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class ArticleCommandServiceTest {
  private final ArticleRepository articleRepository = mock(ArticleRepository.class);
  private final ArticleCommandService service = new ArticleCommandService(articleRepository);
  private final User user = new User("a@b.com", "alice", "pwd", "", "");

  @Test
  public void should_create_and_save_article() {
    NewArticleParam param =
        NewArticleParam.builder()
            .title("Hello World")
            .description("desc")
            .body("body")
            .tagList(Arrays.asList("java", "java", "spring"))
            .build();

    Article article = service.createArticle(param, user);

    Assertions.assertEquals("hello-world", article.getSlug());
    Assertions.assertEquals(user.getId(), article.getUserId());
    Assertions.assertEquals(2, article.getTags().size());
    verify(articleRepository).save(article);
  }

  @Test
  public void should_update_and_save_article() {
    Article article = new Article("Old", "old desc", "old body", Arrays.asList(), user.getId());

    Article updated =
        service.updateArticle(article, new UpdateArticleParam("New Title", "", "new desc"));

    Assertions.assertSame(article, updated);
    Assertions.assertEquals("new-title", updated.getSlug());
    Assertions.assertEquals("old body", updated.getBody());
    Assertions.assertEquals("new desc", updated.getDescription());
    verify(articleRepository).save(article);
  }
}
