package io.spring.graphql;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import io.spring.core.article.Article;
import io.spring.core.article.ArticleRepository;
import io.spring.core.comment.Comment;
import io.spring.core.comment.CommentRepository;
import io.spring.core.favorite.ArticleFavorite;
import io.spring.core.favorite.ArticleFavoriteRepository;
import io.spring.core.service.JwtService;
import io.spring.core.user.FollowRelation;
import io.spring.core.user.User;
import io.spring.core.user.UserRepository;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.joda.time.DateTime;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
public class GraphQLApiIntegrationTest {

  private static final String ARTICLE_FIELDS =
      "slug title description body tagList favorited favoritesCount createdAt updatedAt"
          + " author { username following }";

  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private UserRepository userRepository;
  @Autowired private ArticleRepository articleRepository;
  @Autowired private CommentRepository commentRepository;
  @Autowired private ArticleFavoriteRepository articleFavoriteRepository;
  @Autowired private JwtService jwtService;
  @Autowired private PasswordEncoder passwordEncoder;

  private String suffix;
  private User author;
  private String authorToken;
  private User reader;
  private String readerToken;

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) throws IOException {
    File db = File.createTempFile("graphql-it", ".db");
    db.deleteOnExit();
    registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + db.getAbsolutePath());
  }

  @BeforeEach
  public void setUp() {
    suffix = UUID.randomUUID().toString().substring(0, 8);
    author = saveUser("author" + suffix);
    authorToken = jwtService.toToken(author);
    reader = saveUser("reader" + suffix);
    readerToken = jwtService.toToken(reader);
  }

  private User saveUser(String username) {
    User user =
        new User(
            username + "@example.com",
            username,
            passwordEncoder.encode("secret"),
            "bio of " + username,
            "https://example.com/" + username + ".png");
    userRepository.save(user);
    return user;
  }

  private Article saveArticle(String title, User owner, DateTime createdAt, String... tags) {
    Article article =
        new Article(
            title, "desc " + title, "body " + title, Arrays.asList(tags), owner.getId(), createdAt);
    articleRepository.save(article);
    return article;
  }

  private ResultActions graphql(String query, Map<String, Object> variables, String token)
      throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("query", query);
    body.put("variables", variables);
    MockHttpServletRequestBuilder request =
        post("/graphql")
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body));
    if (token != null) {
      request.header("Authorization", "Token " + token);
    }
    return mvc.perform(request).andExpect(status().isOk());
  }

  private ResultActions graphql(String query, String token) throws Exception {
    return graphql(query, Collections.emptyMap(), token);
  }

  private static Map<String, Object> vars(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  // ---------------------------------------------------------------- users

  @Test
  public void should_create_user_and_return_token_with_profile() throws Exception {
    String username = "new" + suffix;
    Map<String, Object> input =
        vars("email", username + "@example.com", "username", username, "password", "pwd");
    graphql(
            "mutation($input: CreateUserInput) { createUser(input: $input) {"
                + " ... on UserPayload { user { email username token profile { username following } } }"
                + " ... on Error { message } } }",
            vars("input", input),
            null)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.createUser.user.email").value(username + "@example.com"))
        .andExpect(jsonPath("$.data.createUser.user.username").value(username))
        .andExpect(jsonPath("$.data.createUser.user.token", notNullValue()))
        .andExpect(jsonPath("$.data.createUser.user.profile.username").value(username))
        .andExpect(jsonPath("$.data.createUser.user.profile.following").value(false));

    Assertions.assertTrue(userRepository.findByUsername(username).isPresent());
  }

  @Test
  public void should_return_error_payload_when_creating_duplicated_user() throws Exception {
    Map<String, Object> input =
        vars("email", author.getEmail(), "username", author.getUsername(), "password", "pwd");
    graphql(
            "mutation($input: CreateUserInput) { createUser(input: $input) {"
                + " ... on UserPayload { user { username } }"
                + " ... on Error { message errors { key value } } } }",
            vars("input", input),
            null)
        .andExpect(jsonPath("$.data.createUser.message").value("BAD_REQUEST"))
        .andExpect(
            jsonPath("$.data.createUser.errors[*].key", containsInAnyOrder("email", "username")))
        .andExpect(
            jsonPath("$.data.createUser.errors[?(@.key == 'email')].value[0]")
                .value("duplicated email"))
        .andExpect(
            jsonPath("$.data.createUser.errors[?(@.key == 'username')].value[0]")
                .value("duplicated username"));
  }

  @Test
  public void should_login_with_valid_credentials() throws Exception {
    graphql(
            "mutation($email: String!, $password: String!) {"
                + " login(email: $email, password: $password) { user { email username token } } }",
            vars("email", author.getEmail(), "password", "secret"),
            null)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.login.user.username").value(author.getUsername()))
        .andExpect(jsonPath("$.data.login.user.token", notNullValue()));
  }

  @Test
  public void should_return_unauthenticated_error_for_wrong_password() throws Exception {
    graphql(
            "mutation($email: String!, $password: String!) {"
                + " login(email: $email, password: $password) { user { username } } }",
            vars("email", author.getEmail(), "password", "wrong"),
            null)
        .andExpect(jsonPath("$.data.login", nullValue()))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("UNAUTHENTICATED"))
        .andExpect(jsonPath("$.errors[0].path[0]").value("login"));
  }

  @Test
  public void should_return_unauthenticated_error_for_unknown_email() throws Exception {
    graphql(
            "mutation { login(email: \"nobody"
                + suffix
                + "@example.com\", password: \"x\") {"
                + " user { username } } }",
            null)
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("UNAUTHENTICATED"));
  }

  @Test
  public void should_query_me_with_token() throws Exception {
    graphql("{ me { email username token profile { username bio image } } }", authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.me.email").value(author.getEmail()))
        .andExpect(jsonPath("$.data.me.username").value(author.getUsername()))
        .andExpect(jsonPath("$.data.me.token").value(authorToken))
        .andExpect(jsonPath("$.data.me.profile.bio").value(author.getBio()))
        .andExpect(jsonPath("$.data.me.profile.image").value(author.getImage()));
  }

  @Test
  public void should_return_null_me_for_anonymous_user() throws Exception {
    mvc.perform(
            post("/graphql")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Authorization", "Token invalid")
                .content("{\"query\": \"{ me { username } }\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.me", nullValue()));
  }

  @Test
  public void should_update_current_user() throws Exception {
    String newName = "renamed" + suffix;
    Map<String, Object> changes =
        vars("username", newName, "bio", "new bio", "image", "https://example.com/new.png");
    graphql(
            "mutation($changes: UpdateUserInput!) { updateUser(changes: $changes) {"
                + " user { username email profile { bio image } } } }",
            vars("changes", changes),
            authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.updateUser.user.username").value(newName))
        .andExpect(jsonPath("$.data.updateUser.user.email").value(author.getEmail()))
        .andExpect(jsonPath("$.data.updateUser.user.profile.bio").value("new bio"));

    User updated = userRepository.findById(author.getId()).get();
    Assertions.assertEquals(newName, updated.getUsername());
    Assertions.assertEquals("new bio", updated.getBio());
  }

  @Test
  public void should_reject_update_user_with_taken_username() throws Exception {
    graphql(
            "mutation($changes: UpdateUserInput!) { updateUser(changes: $changes) {"
                + " user { username } } }",
            vars("changes", vars("username", reader.getUsername())),
            authorToken)
        .andExpect(jsonPath("$.data.updateUser", nullValue()))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.errors[0].extensions.username[0]").value("username already exist"));
  }

  @Test
  public void should_return_null_when_anonymous_user_updates_profile() throws Exception {
    graphql("mutation { updateUser(changes: { bio: \"x\" }) { user { username } } }", null)
        .andExpect(jsonPath("$.data.updateUser", nullValue()));
  }

  // ---------------------------------------------------------------- profiles & relations

  @Test
  public void should_query_profile() throws Exception {
    userRepository.saveRelation(new FollowRelation(reader.getId(), author.getId()));
    graphql(
            "query($u: String!) { profile(username: $u) { profile { username bio image following } } }",
            vars("u", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.data.profile.profile.username").value(author.getUsername()))
        .andExpect(jsonPath("$.data.profile.profile.bio").value(author.getBio()))
        .andExpect(jsonPath("$.data.profile.profile.following").value(true));
  }

  @Test
  public void should_return_error_for_unknown_profile() throws Exception {
    graphql("{ profile(username: \"ghost" + suffix + "\") { profile { username } } }", null)
        .andExpect(jsonPath("$.data.profile", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_follow_and_unfollow_user() throws Exception {
    graphql(
            "mutation($u: String!) { followUser(username: $u) { profile { username following } } }",
            vars("u", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.followUser.profile.username").value(author.getUsername()))
        .andExpect(jsonPath("$.data.followUser.profile.following").value(true));
    Assertions.assertTrue(userRepository.findRelation(reader.getId(), author.getId()).isPresent());

    graphql(
            "mutation($u: String!) { unfollowUser(username: $u) { profile { following } } }",
            vars("u", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.unfollowUser.profile.following").value(false));
    Assertions.assertFalse(userRepository.findRelation(reader.getId(), author.getId()).isPresent());
  }

  @Test
  public void should_return_errors_for_invalid_follow_requests() throws Exception {
    graphql(
            "mutation { followUser(username: \"ghost" + suffix + "\") { profile { username } } }",
            readerToken)
        .andExpect(jsonPath("$.data.followUser", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    graphql(
            "mutation($u: String!) { unfollowUser(username: $u) { profile { username } } }",
            vars("u", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.data.unfollowUser", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    graphql(
            "mutation($u: String!) { followUser(username: $u) { profile { username } } }",
            vars("u", author.getUsername()),
            null)
        .andExpect(jsonPath("$.data.followUser", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  // ---------------------------------------------------------------- tags

  @Test
  public void should_query_tags() throws Exception {
    saveArticle("tagged " + suffix, author, new DateTime(), "tag-a" + suffix, "tag-b" + suffix);
    graphql("{ tags }", null)
        .andExpect(jsonPath("$.data.tags[?(@ == 'tag-a" + suffix + "')]", hasSize(1)))
        .andExpect(jsonPath("$.data.tags[?(@ == 'tag-b" + suffix + "')]", hasSize(1)));
  }

  // ---------------------------------------------------------------- article mutations

  @Test
  public void should_create_article() throws Exception {
    String title = "How to test " + suffix;
    Map<String, Object> input =
        vars("title", title, "description", "d", "body", "b", "tagList", Arrays.asList("java"));
    graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { "
                + ARTICLE_FIELDS
                + " } } }",
            vars("input", input),
            authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.createArticle.article.title").value(title))
        .andExpect(jsonPath("$.data.createArticle.article.slug").value(Article.toSlug(title)))
        .andExpect(jsonPath("$.data.createArticle.article.tagList[0]").value("java"))
        .andExpect(jsonPath("$.data.createArticle.article.favorited").value(false))
        .andExpect(jsonPath("$.data.createArticle.article.favoritesCount").value(0))
        .andExpect(
            jsonPath("$.data.createArticle.article.author.username").value(author.getUsername()));

    Assertions.assertTrue(articleRepository.findBySlug(Article.toSlug(title)).isPresent());
  }

  @Test
  public void should_create_article_without_tags() throws Exception {
    String title = "no tags " + suffix;
    graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { slug tagList } } }",
            vars("input", vars("title", title, "description", "d", "body", "b")),
            authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.createArticle.article.tagList", hasSize(0)));
  }

  @Test
  public void should_return_bad_request_for_invalid_article() throws Exception {
    saveArticle("taken " + suffix, author, new DateTime());
    graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { slug } } }",
            vars("input", vars("title", "taken " + suffix, "description", "", "body", "b")),
            authorToken)
        .andExpect(jsonPath("$.data.createArticle", nullValue()))
        .andExpect(jsonPath("$.errors[0].extensions.errorType").value("BAD_REQUEST"))
        .andExpect(jsonPath("$.errors[0].extensions.description[0]").value("can't be empty"))
        .andExpect(jsonPath("$.errors[0].extensions.title[0]").value("article name exists"));
  }

  @Test
  public void should_reject_article_mutations_for_anonymous_user() throws Exception {
    graphql(
            "mutation($input: CreateArticleInput!) { createArticle(input: $input) {"
                + " article { slug } } }",
            vars("input", vars("title", "t" + suffix, "description", "d", "body", "b")),
            null)
        .andExpect(jsonPath("$.data.createArticle", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_update_article_by_author() throws Exception {
    Article article = saveArticle("original " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!, $changes: UpdateArticleInput!) {"
                + " updateArticle(slug: $slug, changes: $changes) { article { slug title body description } } }",
            vars(
                "slug",
                article.getSlug(),
                "changes",
                vars("title", "updated " + suffix, "body", "new body")),
            authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.updateArticle.article.title").value("updated " + suffix))
        .andExpect(
            jsonPath("$.data.updateArticle.article.slug")
                .value(Article.toSlug("updated " + suffix)))
        .andExpect(jsonPath("$.data.updateArticle.article.body").value("new body"))
        .andExpect(
            jsonPath("$.data.updateArticle.article.description").value(article.getDescription()));
  }

  @Test
  public void should_reject_update_and_delete_article_by_non_author() throws Exception {
    Article article = saveArticle("protected " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!) { updateArticle(slug: $slug, changes: { body: \"x\" }) {"
                + " article { slug } } }",
            vars("slug", article.getSlug()),
            readerToken)
        .andExpect(jsonPath("$.data.updateArticle", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    graphql(
            "mutation($slug: String!) { deleteArticle(slug: $slug) { success } }",
            vars("slug", article.getSlug()),
            readerToken)
        .andExpect(jsonPath("$.data.deleteArticle", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    Assertions.assertEquals(
        "body protected " + suffix, articleRepository.findById(article.getId()).get().getBody());
  }

  @Test
  public void should_return_error_when_updating_unknown_article() throws Exception {
    graphql(
            "mutation { updateArticle(slug: \"missing-"
                + suffix
                + "\", changes: { body: \"x\" }) {"
                + " article { slug } } }",
            authorToken)
        .andExpect(jsonPath("$.data.updateArticle", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_delete_article_by_author() throws Exception {
    Article article = saveArticle("to delete " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!) { deleteArticle(slug: $slug) { success } }",
            vars("slug", article.getSlug()),
            authorToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.deleteArticle.success").value(true));

    Assertions.assertFalse(articleRepository.findById(article.getId()).isPresent());
  }

  @Test
  public void should_favorite_and_unfavorite_article() throws Exception {
    Article article = saveArticle("favorite me " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!) { favoriteArticle(slug: $slug) {"
                + " article { slug favorited favoritesCount } } }",
            vars("slug", article.getSlug()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.favoriteArticle.article.favorited").value(true))
        .andExpect(jsonPath("$.data.favoriteArticle.article.favoritesCount").value(1));

    graphql(
            "mutation($slug: String!) { unfavoriteArticle(slug: $slug) {"
                + " article { slug favorited favoritesCount } } }",
            vars("slug", article.getSlug()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.unfavoriteArticle.article.favorited").value(false))
        .andExpect(jsonPath("$.data.unfavoriteArticle.article.favoritesCount").value(0));

    Assertions.assertFalse(
        articleFavoriteRepository.find(article.getId(), reader.getId()).isPresent());
  }

  @Test
  public void should_return_error_when_favoriting_unknown_article() throws Exception {
    graphql(
            "mutation { favoriteArticle(slug: \"missing-" + suffix + "\") { article { slug } } }",
            readerToken)
        .andExpect(jsonPath("$.data.favoriteArticle", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  // ---------------------------------------------------------------- article queries

  @Test
  public void should_query_article_by_slug_with_viewer_state() throws Exception {
    Article article = saveArticle("single " + suffix, author, new DateTime(), "java");
    articleFavoriteRepository.save(new ArticleFavorite(article.getId(), reader.getId()));
    userRepository.saveRelation(new FollowRelation(reader.getId(), author.getId()));

    graphql(
            "query($slug: String!) { article(slug: $slug) { " + ARTICLE_FIELDS + " } }",
            vars("slug", article.getSlug()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.article.slug").value(article.getSlug()))
        .andExpect(jsonPath("$.data.article.favorited").value(true))
        .andExpect(jsonPath("$.data.article.favoritesCount").value(1))
        .andExpect(jsonPath("$.data.article.author.username").value(author.getUsername()))
        .andExpect(jsonPath("$.data.article.author.following").value(true))
        .andExpect(jsonPath("$.data.article.createdAt", notNullValue()));
  }

  @Test
  public void should_return_error_for_unknown_article_slug() throws Exception {
    graphql("{ article(slug: \"missing-" + suffix + "\") { slug } }", null)
        .andExpect(jsonPath("$.data.article", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_page_articles_forward_and_backward_with_cursors() throws Exception {
    String tag = "paging" + suffix;
    DateTime now = new DateTime();
    for (int i = 0; i < 3; i++) {
      saveArticle("page " + i + " " + suffix, author, now.minusMinutes(3 - i), tag);
    }

    String firstPage =
        graphql(
                "query($tag: String) { articles(first: 2, withTag: $tag) {"
                    + " edges { cursor node { slug } }"
                    + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } }",
                vars("tag", tag),
                null)
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.data.articles.edges", hasSize(2)))
            .andExpect(
                jsonPath("$.data.articles.edges[0].node.slug")
                    .value(Article.toSlug("page 2 " + suffix)))
            .andExpect(jsonPath("$.data.articles.pageInfo.hasNextPage").value(true))
            .andExpect(jsonPath("$.data.articles.pageInfo.hasPreviousPage").value(false))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String endCursor = JsonPath.read(firstPage, "$.data.articles.pageInfo.endCursor");

    graphql(
            "query($tag: String, $after: String) { articles(first: 2, after: $after, withTag: $tag) {"
                + " edges { node { slug } } pageInfo { hasNextPage } } }",
            vars("tag", tag, "after", endCursor),
            null)
        .andExpect(jsonPath("$.data.articles.edges", hasSize(1)))
        .andExpect(
            jsonPath("$.data.articles.edges[0].node.slug")
                .value(Article.toSlug("page 0 " + suffix)))
        .andExpect(jsonPath("$.data.articles.pageInfo.hasNextPage").value(false));

    String startCursor = JsonPath.read(firstPage, "$.data.articles.pageInfo.startCursor");
    graphql(
            "query($tag: String, $before: String) {"
                + " articles(last: 2, before: $before, withTag: $tag) {"
                + " edges { node { slug } } pageInfo { hasPreviousPage } } }",
            vars("tag", tag, "before", startCursor),
            null)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.articles.edges", hasSize(0)))
        .andExpect(jsonPath("$.data.articles.pageInfo.hasPreviousPage").value(false));
  }

  @Test
  public void should_filter_articles_by_author_and_favorited_by() throws Exception {
    Article mine = saveArticle("mine " + suffix, author, new DateTime());
    saveArticle("theirs " + suffix, reader, new DateTime());
    articleFavoriteRepository.save(new ArticleFavorite(mine.getId(), reader.getId()));

    graphql(
            "query($a: String) { articles(first: 10, authoredBy: $a) { edges { node { slug } } } }",
            vars("a", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.data.articles.edges", hasSize(1)))
        .andExpect(jsonPath("$.data.articles.edges[0].node.slug").value(mine.getSlug()));

    graphql(
            "query($f: String) { articles(first: 10, favoritedBy: $f) {"
                + " edges { node { slug favorited } } } }",
            vars("f", reader.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.data.articles.edges", hasSize(1)))
        .andExpect(jsonPath("$.data.articles.edges[0].node.favorited").value(true));
  }

  @Test
  public void should_require_first_or_last_for_connections() throws Exception {
    graphql("{ articles { edges { cursor } } }", null)
        .andExpect(jsonPath("$.data.articles", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    graphql("{ feed { edges { cursor } } }", authorToken)
        .andExpect(jsonPath("$.data.feed", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_query_feed_of_followed_authors() throws Exception {
    Article article = saveArticle("feed " + suffix, author, new DateTime());
    saveArticle("not followed " + suffix, reader, new DateTime());
    userRepository.saveRelation(new FollowRelation(reader.getId(), author.getId()));

    graphql(
            "{ feed(first: 10) { edges { cursor node { slug author { username following } } }"
                + " pageInfo { hasNextPage } } }",
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.feed.edges", hasSize(1)))
        .andExpect(jsonPath("$.data.feed.edges[0].node.slug").value(article.getSlug()))
        .andExpect(jsonPath("$.data.feed.edges[0].node.author.following").value(true))
        .andExpect(jsonPath("$.data.feed.pageInfo.hasNextPage").value(false));

    graphql("{ feed(last: 10) { edges { node { slug } } } }", readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.feed.edges", hasSize(1)));

    graphql("{ feed(first: 10) { edges { node { slug } } } }", authorToken)
        .andExpect(jsonPath("$.data.feed.edges", hasSize(0)));
  }

  @Test
  public void should_query_profile_articles_favorites_and_feed() throws Exception {
    Article authored = saveArticle("authored " + suffix, author, new DateTime());
    Article favorited = saveArticle("favorited " + suffix, reader, new DateTime());
    articleFavoriteRepository.save(new ArticleFavorite(favorited.getId(), author.getId()));
    userRepository.saveRelation(new FollowRelation(author.getId(), reader.getId()));

    String connection = "(first: 10) { edges { node { slug } } }";
    graphql(
            "query($u: String!) { profile(username: $u) { profile { username"
                + " articles"
                + connection
                + " favorites"
                + connection
                + " feed"
                + connection
                + " } } }",
            vars("u", author.getUsername()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(
            jsonPath("$.data.profile.profile.articles.edges[0].node.slug")
                .value(authored.getSlug()))
        .andExpect(
            jsonPath("$.data.profile.profile.favorites.edges[0].node.slug")
                .value(favorited.getSlug()))
        .andExpect(
            jsonPath("$.data.profile.profile.feed.edges[0].node.slug").value(favorited.getSlug()));

    String backward = "(last: 10) { edges { node { slug } } }";
    graphql(
            "query($u: String!) { profile(username: $u) { profile {"
                + " articles"
                + backward
                + " favorites"
                + backward
                + " feed"
                + backward
                + " } } }",
            vars("u", author.getUsername()),
            null)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.profile.profile.articles.edges", hasSize(1)))
        .andExpect(jsonPath("$.data.profile.profile.favorites.edges", hasSize(1)))
        .andExpect(jsonPath("$.data.profile.profile.feed.edges", hasSize(1)));
  }

  @Test
  public void should_require_first_or_last_for_profile_connections() throws Exception {
    for (String field : Arrays.asList("articles", "favorites", "feed")) {
      graphql(
              "query($u: String!) { profile(username: $u) { profile { "
                  + field
                  + " { edges { cursor } } } } }",
              vars("u", author.getUsername()),
              null)
          .andExpect(jsonPath("$.errors", hasSize(1)));
    }
  }

  // ---------------------------------------------------------------- comments

  @Test
  public void should_add_comment() throws Exception {
    Article article = saveArticle("commented " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!, $body: String!) { addComment(slug: $slug, body: $body) {"
                + " comment { id body createdAt updatedAt author { username } } } }",
            vars("slug", article.getSlug(), "body", "nice post"),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.addComment.comment.id", notNullValue()))
        .andExpect(jsonPath("$.data.addComment.comment.body").value("nice post"))
        .andExpect(
            jsonPath("$.data.addComment.comment.author.username").value(reader.getUsername()));
  }

  @Test
  public void should_return_errors_for_invalid_add_comment() throws Exception {
    graphql(
            "mutation { addComment(slug: \"missing-"
                + suffix
                + "\", body: \"x\") {"
                + " comment { id } } }",
            readerToken)
        .andExpect(jsonPath("$.data.addComment", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    Article article = saveArticle("anon comment " + suffix, author, new DateTime());
    graphql(
            "mutation($slug: String!) { addComment(slug: $slug, body: \"x\") { comment { id } } }",
            vars("slug", article.getSlug()),
            null)
        .andExpect(jsonPath("$.data.addComment", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_page_article_comments() throws Exception {
    Article article = saveArticle("with comments " + suffix, author, new DateTime());
    userRepository.saveRelation(new FollowRelation(reader.getId(), author.getId()));
    commentRepository.save(new Comment("from author", author.getId(), article.getId()));
    commentRepository.save(new Comment("from reader", reader.getId(), article.getId()));

    String query =
        "query($slug: String!) { article(slug: $slug) { slug comments(%s) {"
            + " edges { cursor node { id body author { username following } } }"
            + " pageInfo { startCursor endCursor hasNextPage hasPreviousPage } } } }";

    String response =
        graphql(String.format(query, "first: 1"), vars("slug", article.getSlug()), readerToken)
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.data.article.comments.edges", hasSize(1)))
            .andExpect(jsonPath("$.data.article.comments.pageInfo.hasNextPage").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    List<String> authors =
        JsonPath.read(response, "$.data.article.comments.edges[*].node.author.username");
    Assertions.assertEquals(1, authors.size());

    graphql(String.format(query, "last: 5"), vars("slug", article.getSlug()), readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.article.comments.edges", hasSize(2)))
        .andExpect(
            jsonPath(
                    "$.data.article.comments.edges[?(@.node.author.username == '"
                        + author.getUsername()
                        + "')].node.author.following")
                .value(true))
        .andExpect(jsonPath("$.data.article.comments.pageInfo.hasPreviousPage").value(false));

    graphql(String.format(query, "first: 5"), vars("slug", article.getSlug()), null)
        .andExpect(jsonPath("$.data.article.comments.edges", hasSize(2)));

    graphql(
            "query($slug: String!) { article(slug: $slug) { comments { edges { cursor } } } }",
            vars("slug", article.getSlug()),
            null)
        .andExpect(jsonPath("$.errors", hasSize(1)));
  }

  @Test
  public void should_return_empty_comment_connection() throws Exception {
    Article article = saveArticle("silent " + suffix, author, new DateTime());
    graphql(
            "query($slug: String!) { article(slug: $slug) { comments(first: 5) {"
                + " edges { cursor } pageInfo { startCursor endCursor hasNextPage } } } }",
            vars("slug", article.getSlug()),
            null)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.article.comments.edges", hasSize(0)))
        .andExpect(jsonPath("$.data.article.comments.pageInfo.startCursor", nullValue()))
        .andExpect(jsonPath("$.data.article.comments.pageInfo.endCursor", nullValue()));
  }

  @Test
  public void should_delete_comment_by_its_author() throws Exception {
    Article article = saveArticle("delete comment " + suffix, author, new DateTime());
    Comment comment = new Comment("bye", reader.getId(), article.getId());
    commentRepository.save(comment);

    graphql(
            "mutation($slug: String!, $id: ID!) { deleteComment(slug: $slug, id: $id) { success } }",
            vars("slug", article.getSlug(), "id", comment.getId()),
            readerToken)
        .andExpect(jsonPath("$.errors").doesNotExist())
        .andExpect(jsonPath("$.data.deleteComment.success").value(true));

    Assertions.assertFalse(
        commentRepository.findById(article.getId(), comment.getId()).isPresent());
  }

  @Test
  public void should_reject_comment_deletion_by_stranger_or_for_missing_comment() throws Exception {
    Article article = saveArticle("guarded comment " + suffix, author, new DateTime());
    Comment comment = new Comment("keep", author.getId(), article.getId());
    commentRepository.save(comment);

    String mutation =
        "mutation($slug: String!, $id: ID!) { deleteComment(slug: $slug, id: $id) { success } }";
    graphql(mutation, vars("slug", article.getSlug(), "id", comment.getId()), readerToken)
        .andExpect(jsonPath("$.data.deleteComment", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    graphql(mutation, vars("slug", article.getSlug(), "id", "missing"), readerToken)
        .andExpect(jsonPath("$.data.deleteComment", nullValue()))
        .andExpect(jsonPath("$.errors", hasSize(1)));

    Assertions.assertTrue(commentRepository.findById(article.getId(), comment.getId()).isPresent());
  }
}
