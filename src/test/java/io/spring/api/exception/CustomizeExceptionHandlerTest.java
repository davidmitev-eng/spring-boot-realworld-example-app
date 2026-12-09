package io.spring.api.exception;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import javax.validation.ConstraintViolationException;
import javax.validation.Validation;
import javax.validation.Validator;
import javax.validation.constraints.NotBlank;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

public class CustomizeExceptionHandlerTest {
  private MockMvc mvc;

  @BeforeEach
  public void setUp() {
    mvc =
        MockMvcBuilders.standaloneSetup(new FailingController())
            .setControllerAdvice(new CustomizeExceptionHandler())
            .build();
  }

  @Test
  public void should_render_invalid_request_errors_grouped_by_field() throws Exception {
    mvc.perform(get("/invalid-request"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors.title", containsInAnyOrder("can't be empty", "is too long")))
        .andExpect(jsonPath("$.errors.body[0]").value("can't be empty"));
  }

  @Test
  public void should_render_invalid_authentication_message() throws Exception {
    mvc.perform(get("/invalid-authentication"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.message").value("invalid email or password"));
  }

  @Test
  public void should_render_constraint_violations() throws Exception {
    mvc.perform(get("/constraint-violation"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors.name[0]").value("can't be empty"));
  }

  @Test
  public void should_expose_errors_of_invalid_request_exception() {
    BeanPropertyBindingResult errors = new BeanPropertyBindingResult(new Object(), "target");
    InvalidRequestException exception = new InvalidRequestException(errors);
    Assertions.assertSame(errors, exception.getErrors());
    Assertions.assertEquals(
        Collections.emptyList(), new ErrorResource(Collections.emptyList()).getFieldErrors());
  }

  static class Named {
    @NotBlank(message = "can't be empty")
    private final String name;

    Named(String name) {
      this.name = name;
    }

    public String getName() {
      return name;
    }
  }

  static class Post {
    private final String title;
    private final String body;

    Post(String title, String body) {
      this.title = title;
      this.body = body;
    }

    public String getTitle() {
      return title;
    }

    public String getBody() {
      return body;
    }
  }

  @RestController
  static class FailingController {
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @GetMapping("/invalid-request")
    public void invalidRequest() {
      BeanPropertyBindingResult errors = new BeanPropertyBindingResult(new Post("", ""), "post");
      errors.rejectValue("title", "NotBlank", "can't be empty");
      errors.rejectValue("title", "Size", "is too long");
      errors.rejectValue("body", "NotBlank", "can't be empty");
      throw new InvalidRequestException(errors);
    }

    @GetMapping("/invalid-authentication")
    public void invalidAuthentication() {
      throw new InvalidAuthenticationException();
    }

    @GetMapping("/constraint-violation")
    public void constraintViolation() {
      throw new ConstraintViolationException(validator.validate(new Named("")));
    }
  }
}
