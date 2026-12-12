package com.taskmanager.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.taskmanager.api.support.ApiClient;
import com.taskmanager.api.support.ApiClient.Response;
import com.taskmanager.api.support.ApiClient.Session;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * Projects and membership over real HTTP on PostgreSQL, with the spec's three people
 * (section 12): an owner, a member and a non-member. Covers the owner / member / non-member
 * table of the architecture doc for projects and members, plus archiving and member removal.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class ProjectFlowIntegrationTest {

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	private ApiClient api;

	private Session owner;

	private Session member;

	private Session outsider;

	private String projectId;

	@BeforeEach
	void setUp() throws Exception {
		api = new ApiClient(port);
		owner = api.newUser("Olivia Owner");
		member = api.newUser("Max Member");
		outsider = api.newUser("Nora Outsider");

		Response created = api.post("/api/projects", "{\"name\":\"Website\",\"description\":\"Redesign\"}", owner);
		assertThat(created.status()).isEqualTo(201);
		projectId = created.json().get("id").asString();
		assertThat(api.post(members(), "{\"email\":\"%s\"}".formatted(member.email().toUpperCase()), owner).status())
				.isEqualTo(201);
	}

	private String project() {
		return "/api/projects/" + projectId;
	}

	private String members() {
		return project() + "/members";
	}

	private static List<String> ids(JsonNode array, String field) {
		List<String> ids = new ArrayList<>();
		array.forEach(node -> ids.add(node.get(field).asString()));
		return ids;
	}

	private UUID insertTask(String projectId, UUID assigneeId) {
		return jdbc.queryForObject("INSERT INTO tasks (project_id, title, assignee_id) VALUES (?, 'Task', ?) RETURNING id",
				UUID.class, UUID.fromString(projectId), assigneeId);
	}

	private UUID assigneeOf(UUID taskId) {
		return jdbc.queryForObject("SELECT assignee_id FROM tasks WHERE id = ?", UUID.class, taskId);
	}

	@Test
	void createdProjectHasTheCreatorAsOwnerAndMember() throws Exception {
		Response project = api.get(project(), owner);

		assertThat(project.status()).isEqualTo(200);
		assertThat(project.json().get("name").asString()).isEqualTo("Website");
		assertThat(project.json().get("description").asString()).isEqualTo("Redesign");
		assertThat(project.json().get("archived").asBoolean()).isFalse();
		assertThat(project.json().get("myRole").asString()).isEqualTo("OWNER");
		assertThat(project.json().get("owner").get("id").asString()).isEqualTo(owner.id().toString());
		assertThat(project.body()).doesNotContain("password");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM project_members WHERE project_id = ? AND user_id = ?",
				Integer.class, UUID.fromString(projectId), owner.id())).isOne();
	}

	@Test
	void eachUserSeesOnlyTheirOwnProjectsWithTheirRole() throws Exception {
		Response ownerList = api.get("/api/projects", owner);
		Response memberList = api.get("/api/projects", member);
		Response outsiderList = api.get("/api/projects", outsider);

		assertThat(ids(ownerList.json(), "id")).containsExactly(projectId);
		assertThat(ownerList.json().get(0).get("myRole").asString()).isEqualTo("OWNER");
		assertThat(ownerList.json().get(0).get("memberCount").asLong()).isEqualTo(2);
		assertThat(ids(memberList.json(), "id")).containsExactly(projectId);
		assertThat(memberList.json().get(0).get("myRole").asString()).isEqualTo("MEMBER");
		assertThat(outsiderList.json()).isEmpty();
	}

	@Test
	void listIsNewestFirstAndCanFilterArchived() throws Exception {
		String second = api.post("/api/projects", "{\"name\":\"Second\"}", owner).json().get("id").asString();
		assertThat(api.post("/api/projects/" + second + "/archive", null, owner).status()).isEqualTo(200);

		assertThat(ids(api.get("/api/projects", owner).json(), "id")).containsExactly(second, projectId);
		assertThat(ids(api.get("/api/projects?archived=true", owner).json(), "id")).containsExactly(second);
		assertThat(ids(api.get("/api/projects?archived=false", owner).json(), "id")).containsExactly(projectId);
	}

	@Test
	void membersCanReadButNotChangeTheProject() throws Exception {
		assertThat(api.get(project(), member).json().get("myRole").asString()).isEqualTo("MEMBER");
		Response memberList = api.get(members(), member);
		assertThat(memberList.status()).isEqualTo(200);
		assertThat(ids(memberList.json(), "userId")).containsExactly(owner.id().toString(), member.id().toString());
		assertThat(memberList.json().get(0).get("owner").asBoolean()).isTrue();

		Response edit = api.patchCurrent(project(), "{\"name\":\"Hijacked\"}", member);
		assertThat(edit.status()).isEqualTo(403);
		assertThat(edit.json().get("message").asString()).isEqualTo("Only the project owner can do this");
		assertThat(api.post(project() + "/archive", null, member).status()).isEqualTo(403);
		assertThat(api.post(project() + "/archive", null, owner).status()).isEqualTo(200);
		assertThat(api.post(project() + "/unarchive", null, member).status()).isEqualTo(403);
		assertThat(api.get(project(), owner).json().get("archived").asBoolean()).isTrue();
		assertThat(api.post(project() + "/unarchive", null, owner).status()).isEqualTo(200);
		assertThat(api.post(members(), "{\"email\":\"%s\"}".formatted(outsider.email()), member).status())
				.isEqualTo(403);
		assertThat(api.delete(members() + "/" + owner.id(), member).status()).isEqualTo(403);
		assertThat(api.get(project(), owner).json().get("name").asString()).isEqualTo("Website");
	}

	@Test
	void nonMembersGet404ForEverythingLikeAMissingProject() throws Exception {
		List<Response> responses = List.of(
				api.get(project(), outsider),
				api.patchCurrent(project(), "{\"name\":\"X\"}", outsider),
				api.post(project() + "/archive", null, outsider),
				api.post(project() + "/unarchive", null, outsider),
				api.get(members(), outsider),
				api.post(members(), "{\"email\":\"%s\"}".formatted(outsider.email()), outsider),
				api.delete(members() + "/" + member.id(), outsider),
				api.get("/api/projects/" + UUID.randomUUID(), owner));

		assertThat(responses).allSatisfy(response -> {
			assertThat(response.status()).isEqualTo(404);
			assertThat(response.json().get("message").asString()).isEqualTo("Project not found");
		});
		assertThat(api.get(members(), owner).json()).hasSize(2);
	}

	@Test
	void ownerCanEditOnlyTheFieldsSent() throws Exception {
		String before = api.get(project(), owner).json().get("updatedAt").asString();

		Response renamed = api.patchCurrent(project(), "{\"name\":\"  Website v2 \"}", owner);
		assertThat(renamed.status()).isEqualTo(200);
		assertThat(renamed.json().get("name").asString()).isEqualTo("Website v2");
		assertThat(renamed.json().get("description").asString()).isEqualTo("Redesign");
		assertThat(renamed.json().get("updatedAt").asString()).isNotEqualTo(before);

		Response cleared = api.patchCurrent(project(), "{\"description\":\"\"}", owner);
		assertThat(cleared.json().get("name").asString()).isEqualTo("Website v2");
		assertThat(cleared.json().has("description") && !cleared.json().get("description").isNull()).isFalse();

		assertThat(api.patchCurrent(project(), "{\"name\":\"\"}", owner).status()).isEqualTo(400);
	}

	@Test
	void addingMembersChecksTheEmail() throws Exception {
		Response unknown = api.post(members(), "{\"email\":\"nobody-%s@example.com\"}".formatted(UUID.randomUUID()),
				owner);
		assertThat(unknown.status()).isEqualTo(404);
		assertThat(unknown.json().get("message").asString()).isEqualTo("No user with this email");

		Response again = api.post(members(), "{\"email\":\"%s\"}".formatted(member.email()), owner);
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.json().get("message").asString()).isEqualTo("User is already a member of this project");
		assertThat(api.post(members(), "{\"email\":\"%s\"}".formatted(owner.email()), owner).status()).isEqualTo(409);
		assertThat(api.post(members(), "{\"email\":\"bad\"}", owner).status()).isEqualTo(400);

		Response added = api.post(members(), "{\"email\":\"%s\"}".formatted(outsider.email()), owner);
		assertThat(added.status()).isEqualTo(201);
		assertThat(added.json().get("userId").asString()).isEqualTo(outsider.id().toString());
		// The new member sees the project at once.
		assertThat(ids(api.get("/api/projects", outsider).json(), "id")).containsExactly(projectId);
	}

	@Test
	void removingAMemberUnassignsTheirTasksInThatProjectOnly() throws Exception {
		UUID memberTask1 = insertTask(projectId, member.id());
		UUID memberTask2 = insertTask(projectId, member.id());
		UUID ownerTask = insertTask(projectId, owner.id());
		String otherProject = api.post("/api/projects", "{\"name\":\"Other\"}", owner).json().get("id").asString();
		api.post("/api/projects/" + otherProject + "/members", "{\"email\":\"%s\"}".formatted(member.email()), owner);
		UUID taskElsewhere = insertTask(otherProject, member.id());

		Response removed = api.delete(members() + "/" + member.id(), owner);

		assertThat(removed.status()).isEqualTo(204);
		assertThat(removed.body()).isEmpty();
		assertThat(assigneeOf(memberTask1)).isNull();
		assertThat(assigneeOf(memberTask2)).isNull();
		assertThat(assigneeOf(ownerTask)).isEqualTo(owner.id());
		assertThat(assigneeOf(taskElsewhere)).isEqualTo(member.id());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM tasks WHERE id IN (?, ?)", Integer.class, memberTask1,
				memberTask2)).isEqualTo(2);

		// The removed user can't see the project any more.
		assertThat(api.get(project(), member).status()).isEqualTo(404);
		assertThat(ids(api.get("/api/projects", member).json(), "id")).containsExactly(otherProject);
		assertThat(api.delete(members() + "/" + member.id(), owner).status()).isEqualTo(404);
	}

	@Test
	void theOwnerCantBeRemoved() throws Exception {
		Response response = api.delete(members() + "/" + owner.id(), owner);

		assertThat(response.status()).isEqualTo(409);
		assertThat(response.json().get("message").asString()).isEqualTo("The project owner can't be removed");
		assertThat(api.get(members(), owner).json()).hasSize(2);
	}

	@Test
	void archivedProjectsAreReadOnlyForEveryone() throws Exception {
		Response archived = api.post(project() + "/archive", null, owner);
		assertThat(archived.status()).isEqualTo(200);
		assertThat(archived.json().get("archived").asBoolean()).isTrue();

		Response again = api.post(project() + "/archive", null, owner);
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.json().get("message").asString()).isEqualTo("Project is already archived");

		List<Response> changes = List.of(
				api.patchCurrent(project(), "{\"name\":\"X\"}", owner),
				api.post(members(), "{\"email\":\"%s\"}".formatted(outsider.email()), owner),
				api.delete(members() + "/" + member.id(), owner),
				// Archived is checked before the role, so a member also gets 409 here.
				api.patchCurrent(project(), "{\"name\":\"X\"}", member));
		assertThat(changes).allSatisfy(response -> {
			assertThat(response.status()).isEqualTo(409);
			assertThat(response.json().get("message").asString()).isEqualTo("Project is archived and can't be changed");
		});

		// Still readable by its members, still hidden from outsiders.
		assertThat(api.get(project(), member).status()).isEqualTo(200);
		assertThat(api.get(members(), member).json()).hasSize(2);
		assertThat(api.get(project(), outsider).status()).isEqualTo(404);
		assertThat(api.get(project(), owner).json().get("name").asString()).isEqualTo("Website");
	}

	@Test
	void theOwnerCanRestoreAnArchivedProjectAndChangeItAgain() throws Exception {
		Response notArchived = api.post(project() + "/unarchive", null, owner);
		assertThat(notArchived.status()).isEqualTo(409);
		assertThat(notArchived.json().get("message").asString()).isEqualTo("Project is not archived");

		assertThat(api.post(project() + "/archive", null, owner).status()).isEqualTo(200);
		Response restored = api.post(project() + "/unarchive", null, owner);
		assertThat(restored.status()).isEqualTo(200);
		assertThat(restored.json().get("archived").asBoolean()).isFalse();

		Response again = api.post(project() + "/unarchive", null, owner);
		assertThat(again.status()).isEqualTo(409);
		assertThat(again.json().get("message").asString()).isEqualTo("Project is not archived");

		// Changes work again, for the owner and for members, and the list filter follows.
		Response edit = api.patchCurrent(project(), "{\"name\":\"Website v2\"}", owner);
		assertThat(edit.status()).isEqualTo(200);
		assertThat(edit.json().get("name").asString()).isEqualTo("Website v2");
		assertThat(api.post(members(), "{\"email\":\"%s\"}".formatted(outsider.email()), owner).status())
				.isEqualTo(201);
		assertThat(ids(api.get("/api/projects?archived=true", owner).json(), "id")).doesNotContain(projectId);
		assertThat(ids(api.get("/api/projects?archived=false", owner).json(), "id")).contains(projectId);
	}

}
