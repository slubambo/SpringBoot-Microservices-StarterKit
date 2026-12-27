package com.microservices.templateservice;

import java.util.Map;

import com.microservices.test.FakeUserService;
import com.microservices.test.TestDatabase;
import com.nimbusds.jwt.JWTClaimsSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;

import static com.microservices.test.Requests.send;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import({ TestDatabase.class, FakeUserService.Config.class })
class NoteApiTests {

	private static final String NOTES = "/template/notes";

	@Autowired
	private RestTestClient client;

	@Autowired
	private FakeUserService userService;

	private String amina;

	private String brian;

	private String admin;

	@BeforeEach
	void people() {
		amina = userService.tokenFor(7, "amina", "USER");
		brian = userService.tokenFor(8, "brian", "USER");
		admin = userService.tokenFor(1, "boss", "USER", "ADMIN");
		userService.respond("/user/7", 200, "{\"id\":7,\"name\":\"Amina\",\"username\":\"amina\"}");
	}

	@Test
	void aNoteRecordsWhoWroteItAndWhen() {
		String note = create(amina, "Shopping");

		send(client, HttpMethod.GET, note, amina, null).expectStatus().isOk().expectBody()
				.jsonPath("$.title").isEqualTo("Shopping")
				.jsonPath("$.createdBy").isEqualTo(7)
				.jsonPath("$.createdAt").isNotEmpty()
				.jsonPath("$.authorName").isEqualTo("Amina");
	}

	@Test
	void theAuthorIsLookedUpOnBehalfOfTheCaller() {
		send(client, HttpMethod.GET, create(amina, "Relay"), amina, null).expectStatus().isOk();

		JWTClaimsSet token = userService.tokenReceivedAt("/user/7");
		assertThat(token.getSubject()).isEqualTo("7");
		assertThat(token.getAudience()).as("where the token works").containsExactly("user-service");
	}

	@Test
	void aTokenThatIsMeantForAnotherServiceIsRefused() {
		send(client, HttpMethod.GET, NOTES, userService.tokenForAnotherService(), null).expectStatus().isUnauthorized();
	}

	@Test
	void aNoteIsStillReadableWhenTheUserServiceFails() {
		userService.respond("/user/7", 500, "{}");

		send(client, HttpMethod.GET, create(amina, "Resilient"), amina, null).expectStatus().isOk().expectBody()
				.jsonPath("$.title").isEqualTo("Resilient")
				.jsonPath("$.authorName").doesNotExist();
	}

	@Test
	void aNewSigningKeyIsPickedUp() {
		send(client, HttpMethod.GET, NOTES, amina, null).expectStatus().isOk();

		userService.changeKey();

		send(client, HttpMethod.GET, NOTES, userService.tokenFor(7, "amina", "USER"), null).expectStatus().isOk();
		send(client, HttpMethod.GET, NOTES, amina, null).expectStatus().isUnauthorized();
	}

	@Test
	void onlyTheAuthorCanChangeANote() {
		String note = create(amina, "Before");
		Map<String, String> change = Map.of("title", "After", "body", "changed");

		send(client, HttpMethod.PUT, note, brian, change).expectStatus().isNotFound();
		send(client, HttpMethod.PUT, note, admin, change).expectStatus().isForbidden();
		send(client, HttpMethod.PUT, note, amina, change).expectStatus().isOk().expectBody()
				.jsonPath("$.title").isEqualTo("After")
				.jsonPath("$.updatedBy").isEqualTo(7);
	}

	@Test
	void notesArePrivateButAdminsCanReadAndDeleteThem() {
		String note = create(amina, "Private");

		send(client, HttpMethod.GET, note, brian, null).expectStatus().isNotFound();
		send(client, HttpMethod.DELETE, note, brian, null).expectStatus().isNotFound();
		send(client, HttpMethod.GET, note, admin, null).expectStatus().isOk();
		send(client, HttpMethod.DELETE, note, admin, null).expectStatus().isNoContent();
		send(client, HttpMethod.GET, note, amina, null).expectStatus().isNotFound();
	}

	@Test
	void theListIsPagedAndShowsOnlyYourOwnNotes() {
		String carol = userService.tokenFor(9, "carol", "USER");
		create(carol, "First");
		create(carol, "Second");
		create(brian, "Not for Carol");

		send(client, HttpMethod.GET, NOTES + "?size=1&sort=createdAt,desc", carol, null).expectStatus().isOk().expectBody()
				.jsonPath("$.content.length()").isEqualTo(1)
				.jsonPath("$.content[0].title").isEqualTo("Second")
				.jsonPath("$.page.totalElements").isEqualTo(2);
	}

	@Test
	void everyErrorIsAProblemDetail() {
		problem(send(client, HttpMethod.POST, NOTES, amina, Map.of("title", " ", "body", "x")), 400)
				.jsonPath("$.errors.title").isNotEmpty();
		problem(send(client, HttpMethod.GET, NOTES + "/999999", amina, null), 404).jsonPath("$.detail").isNotEmpty();
		problem(send(client, HttpMethod.GET, NOTES + "?sort=nonsense", amina, null), 400);
		problem(send(client, HttpMethod.GET, NOTES, null, null), 401).jsonPath("$.title").isEqualTo("Unauthorized");
		problem(send(client, HttpMethod.GET, NOTES, userService.tokenSignedWithAnotherKey(), null), 401);
		problem(send(client, HttpMethod.PUT, create(amina, "Mine"), admin, Map.of("title", "x", "body", "y")), 403);
	}

	@Test
	void theApiIsDocumented() {
		client.get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody()
				.jsonPath("$.paths['/template/notes'].post").exists()
				.jsonPath("$.paths['/template/notes/{id}'].get.parameters.length()").isEqualTo(1)
				.jsonPath("$.components.securitySchemes.token.scheme").isEqualTo("bearer")
				.jsonPath("$.servers[0].url").isEqualTo("/");
	}

	private String create(String token, String title) {
		return send(client, HttpMethod.POST, NOTES, token, Map.of("title", title, "body", "text")).expectStatus().isCreated()
				.returnResult(Void.class).getResponseHeaders().getLocation().toString();
	}

	private RestTestClient.BodyContentSpec problem(ResponseSpec response, int status) {
		return response.expectStatus().isEqualTo(status).expectHeader()
				.contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON).expectBody()
				.jsonPath("$.status").isEqualTo(status);
	}

}
