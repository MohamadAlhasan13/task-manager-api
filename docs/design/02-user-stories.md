# 2. User Stories

Format: *As a … I want … so that …*, followed by acceptance criteria (AC).
Each story links to its functional requirement (FR) from the [requirements summary](01-requirements-summary.md).

Roles: **Visitor** (not logged in), **User** (logged in), **Owner** (owner of the project), **Member** (member, not owner), **Non-member**.

---

## Epic A: Accounts

### US-01 Register (FR-01)
As a **visitor**, I want to create an account with my name, email and password, so that I can use the app.
- AC1: Name, email and password are required. Email must be valid. Password must be at least 8 characters.
- AC2: Emails are compared case-insensitively (`Ana@X.com` = `ana@x.com`).
- AC3: An email that is already registered returns **409** with a clear message.
- AC4: Invalid input returns **400** with an error per field, shown next to each form field.
- AC5: The password is stored as a BCrypt hash, never in plain text.

### US-02 Log in (FR-02)
As a **visitor**, I want to log in with my email and password, so that I can reach my projects.
- AC1: Correct credentials return a JWT that expires (60 minutes).
- AC2: Wrong email or password returns **401** with the same message for both (don't reveal which one was wrong).
- AC3: After login I land on my projects list.
- AC4: The token is held in memory only; reloading the page asks me to log in again.

### US-03 Log out (FR-02)
As a **user**, I want to log out, so that nobody else can use my session.
- AC1: Logout clears the token on the client and returns me to the login page.
- AC2: Protected pages are no longer reachable without logging in again.

### US-04 View my profile (FR-03)
As a **user**, I want to see my name and email, so that I know which account I'm using.
- AC1: `GET /api/users/me` returns id, name, email, created date.
- AC2: The response never contains the password hash.

---

## Epic B: Projects and membership

### US-05 Create a project (FR-04)
As a **user**, I want to create a project with a name and description, so that I can organize work.
- AC1: Name is required (1–100 characters). Description is optional (up to 2000).
- AC2: I become the owner, and I'm also added as a member.
- AC3: Returns **201** with the new project.

### US-06 See my projects (FR-04)
As a **user**, I want a list of projects I belong to, so that I can open one.
- AC1: Only projects where I am a member (or owner) are listed.
- AC2: Each item shows name, my role (Owner/Member), number of members and whether it is archived.
- AC3: An empty list shows a helpful "create your first project" message.

### US-07 Edit a project (FR-04)
As an **owner**, I want to change the project's name and description, so that it stays accurate.
- AC1: Only the owner can edit (**403** for members).
- AC2: Editing an archived project returns **409**.
- AC3: `updated_at` changes.

### US-08 Archive a project (FR-04, business rules)
As an **owner**, I want to archive a finished project, so that it's read-only but still visible.
- AC1: Only the owner can archive.
- AC2: After archiving, any change to the project, its members, tasks or comments returns **409**.
- AC3: Members can still view everything in it.

### US-08b Restore an archived project (FR-04, D-47)
As an **owner**, I want to restore an archived project, so that the team can work in it again.
- AC1: Only the owner can restore (**403** for members, **404** for non-members).
- AC2: Restoring a project that isn't archived returns **409**.
- AC3: After restoring, the project, its members, tasks and comments can be changed again.

### US-09 Add a member (FR-05)
As an **owner**, I want to add a registered user by email, so that they can work on the project.
- AC1: Unknown email returns **404** ("No user with this email").
- AC2: A user who is already a member returns **409**.
- AC3: The new member immediately sees the project in their list.

### US-10 Remove a member (FR-05)
As an **owner**, I want to remove a member, so that people who left no longer have access.
- AC1: The owner can't remove themselves (**409**).
- AC2: In one transaction, the member is removed and all their tasks in this project become unassigned.
- AC3: The removed user gets **404** for the project afterwards.

### US-11 See members (FR-05)
As a **member**, I want to see who is in the project, so that I know who I'm working with.
- AC1: Lists name, email and whether each person is the owner.

---

## Epic C: Tasks

### US-12 Create a task (FR-06, FR-08)
As an **owner**, I want to create a task with a title and optional description, assignee, priority and due date, so that work is tracked.
- AC1: Title is required (1–200 characters, not just spaces).
- AC2: Status starts as **TODO**; priority defaults to **MEDIUM**.
- AC3: An assignee who is not a project member returns **400** (`assigneeId` field error).
- AC4: Returns **201**. Members can't create tasks (**403**).

### US-13 Edit or reassign a task (FR-06)
As an **owner**, I want to change any task field, including the assignee, so that plans stay current.
- AC1: Only the owner can edit fields other than status (**403** for members).
- AC2: The same assignee rule as US-12 applies. Assignee can be cleared.

### US-14 Delete a task (FR-06, business rules)
As an **owner**, I want to delete a task, so that mistakes don't clutter the board.
- AC1: Deleting removes the task and all its comments in one transaction.
- AC2: Returns **204**. Members get **403**.

### US-15 Change task status (FR-07)
As a **member assigned to a task**, I want to move it between TODO, IN_PROGRESS and DONE, so that the team sees progress.
- AC1: Allowed for the owner and the assigned member only. Other members get **403**.
- AC2: Only the three valid values are accepted (**400** otherwise).
- AC3: Any status can move to any other status (no fixed order in V1).

### US-16 Find tasks (FR-09)
As a **member**, I want to search and filter tasks, so that I can find what matters.
- AC1: Search matches part of the title, ignoring case.
- AC2: Filters: status, priority, assignee (including "unassigned"). Filters can be combined.
- AC3: Results are paginated (default 20, max 100 per page).
- AC4: Sort by created date or due date, ascending or descending. Tasks without a due date go last.

### US-17 View task details (FR-06, FR-10)
As a **member**, I want to open a task and see all its details and comments, so that I have full context.
- AC1: Shows title, description, status, priority, assignee, due date, created/updated times and comments.

---

## Epic D: Collaboration and overview

### US-18 Comment on a task (FR-10)
As a **member**, I want to add a comment to a task, so that I can discuss it.
- AC1: Body is required (1–2000 characters).
- AC2: Each comment shows the author's name and the time, oldest first.
- AC3: Not allowed on archived projects (**409**).

### US-18b Edit or delete my own comment (FR-10, D-48)
As a **member**, I want to fix or remove a comment I wrote, so that the discussion stays correct.
- AC1: Only the author can edit or delete a comment (**403** for everyone else, the owner included).
- AC2: An edited comment shows that it was edited; editing needs the comment's current `version` (**409** if it changed since it was loaded).
- AC3: Not allowed on archived projects (**409**).

### US-19 Project dashboard (FR-11)
As a **member**, I want a dashboard for a project, so that I see its state at a glance.
- AC1: Count of tasks for each status (TODO, IN_PROGRESS, DONE), including zeros.
- AC2: Overdue tasks: due date before today (UTC) and status not DONE.
- AC3: Tasks assigned to me in this project.

---

## Epic E: Security (cross-cutting)

### US-20 Project isolation (business rules)
As a **user**, I want my projects to be invisible to people outside them, so that our work stays private.
- AC1: A non-member gets **404** for every project, member, task, comment and dashboard URL in that project, never 403, so they can't tell it exists.
- AC2: A member trying an owner-only action gets **403**.
- AC3: Requests without a valid token get **401**.

---

## Acceptance journey (spec section 12)
Demonstrated with three accounts, **Alice** (owner), **Bob** (member) and **Carol** (non-member):
1. All three register and log in.
2. Alice creates a project and adds Bob by email.
3. Alice creates tasks, one assigned to Bob, one unassigned.
4. Bob moves his task to IN_PROGRESS and comments; Bob can't edit its title (403) or change the unassigned task's status (403).
5. Carol gets 404 for the project, its tasks and its dashboard.
6. Alice filters and sorts tasks and checks the dashboard (counts, overdue, assigned to me).
7. Alice removes Bob; Bob's task becomes unassigned and Bob gets 404.
8. Alice archives the project; any change now returns 409, but reading still works. Alice restores it and changes work again.
