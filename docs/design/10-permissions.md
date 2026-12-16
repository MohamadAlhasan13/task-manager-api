# Permissions

Who may do what, for every endpoint of the API, how the screens follow the same rules, and where each rule is tested. Phase 4, 2026-12-13. Checked against the code on `develop` (`service/*Service.java`, `service/ProjectAccess.java`) and the frontend's `features/tasks/permissions.ts`.

**The backend decides.** Every rule below is checked in the service layer on every request. The screens only hide what would be refused, so nobody sees a button that can't work. Hiding a button is never the protection. Supabase Row Level Security isn't used for this (spec: don't rely on RLS alone).

## Roles
| Role | Who |
|---|---|
| **Owner** | The user who created the project. One per project; ownership can't be transferred (team lead, 2026-12-12). The owner is also a member. |
| **Assignee** | A member who is the assignee of the task in question. |
| **Member** | Any user in the project's member list who isn't the owner. |
| **Outsider** | A signed-in user who isn't a member of the project. |
| **Anonymous** | No valid token. Every `/api/**` endpoint except health, register and login answers **401**. |

## Order of the checks
Each request is checked in this order. The first failing check decides the answer.

1. **Signed in?** No valid JWT → **401** (security filter).
2. **The project, task or comment exists, and the user is a member of the project?** No → **404**, with the same message either way ("Project not found", "Task not found"). An outsider can't tell "doesn't exist" from "not yours", so IDs can't be probed.
3. **The project is archived and the request changes something?** → **409** "Project is archived and can't be changed". This comes before the role check, so a member trying an owner-only change on an archived project gets 409, not 403.
4. **Allowed for this role?** No → **403**.
5. **Is the `version` sent the current one?** No → **409** "…was changed by someone else. Reload it and try again." (optimistic locking, D-43). Only after the user is allowed to make the change at all.

## Table
✅ allowed · **403** not allowed for this role · **404** hidden · **409** conflict. "Archived" is what happens when the project is archived.

### Account
| Action | Endpoint | Who | Notes |
|---|---|---|---|
| Health check | `GET /api/health` | Anyone | No token needed |
| Register | `POST /api/auth/register` | Anyone | Same email, any letter case → 409 "Email is already registered" |
| Sign in | `POST /api/auth/login` | Anyone | Unknown email and wrong password give the same 401 "Invalid email or password" |
| My profile | `GET /api/users/me` | Any signed-in user | Only their own account |

### Projects
| Action | Endpoint | Owner | Member | Outsider | Archived |
|---|---|---|---|---|---|
| List my projects | `GET /api/projects` | ✅ | ✅ | ✅ (only projects they belong to, each with their role) | `?archived=false` active only, `?archived=true` archived only, no filter both. The screen asks for active only until "Show archived" is ticked |
| Create a project | `POST /api/projects` | Any signed-in user, who becomes its owner | | | |
| View a project | `GET /api/projects/{id}` | ✅ | ✅ | 404 | ✅ readable |
| Edit name or description | `PATCH /api/projects/{id}` | ✅ | 403 | 404 | 409 |
| Archive | `POST /api/projects/{id}/archive` | ✅ | 403 | 404 | 409 "Project is already archived" |
| Restore | `POST /api/projects/{id}/unarchive` | 409 "Project is not archived" (active project) | 409 (active), 403 (archived) | 404 | Owner ✅ (D-47) |

### Members
| Action | Endpoint | Owner | Member | Outsider | Archived |
|---|---|---|---|---|---|
| List members | `GET /api/projects/{id}/members` | ✅ | ✅ | 404 | ✅ readable |
| Add a member by email | `POST /api/projects/{id}/members` | ✅ | 403 | 404 | 409 |
| Remove a member | `DELETE /api/projects/{id}/members/{userId}` | ✅ | 403 | 404 | 409 |

- Adding: unknown email → 404 "No user with this email"; already a member → 409 "User is already a member of this project". Emails match in any letter case.
- Removing: the owner can't be removed (409 "The project owner can't be removed"); a user who isn't a member → 404 "Member not found". The removed member's tasks in that project become unassigned, and they lose access at once (their next request gets 404).

### Tasks
| Action | Endpoint | Owner | Assignee | Other member | Outsider | Archived |
|---|---|---|---|---|---|---|
| List, search, filter, sort | `GET /api/projects/{id}/tasks` | ✅ | ✅ | ✅ | 404 | ✅ readable |
| View a task | `GET /api/tasks/{id}` | ✅ | ✅ | ✅ | 404 "Task not found" | ✅ readable |
| Create a task | `POST /api/projects/{id}/tasks` | ✅ | 403 | 403 | 404 | 409 |
| Edit, assign, set due date | `PATCH /api/tasks/{id}` | ✅ | 403 | 403 | 404 | 409 |
| Change the status | `PATCH /api/tasks/{id}/status` | ✅ | ✅ | 403 | 404 | 409 |
| Delete a task (and its comments) | `DELETE /api/tasks/{id}` | ✅ | 403 | 403 | 404 | 409 |

- The assignee must be a member of the project: otherwise 400 "Assignee must be a member of this project".
- A status change by another member: 403 "Only the project owner or the assignee can change the status".
- Edits and status changes send the `version` the screen last saw; a stale one gets 409 (step 5).

### Comments
| Action | Endpoint | Author | Owner (not author) | Other member | Outsider | Archived |
|---|---|---|---|---|---|---|
| List a task's comments | `GET /api/tasks/{id}/comments` | ✅ | ✅ | ✅ | 404 | ✅ readable |
| Add a comment | `POST /api/tasks/{id}/comments` | Any member ✅ | ✅ | ✅ | 404 | 409 |
| Edit a comment | `PATCH /api/tasks/{id}/comments/{commentId}` | ✅ | 403 | 403 | 404 | 409 |
| Delete a comment | `DELETE /api/tasks/{id}/comments/{commentId}` | ✅ | 403 | 403 | 404 | 409 |

- Only the author edits or deletes a comment, **the project owner included** (team lead, 2026-12-12; D-48). 403 "Only the author can change this comment".
- A comment ID that isn't on that task → 404 "Comment not found".

### Dashboard
| Action | Endpoint | Owner | Member | Outsider | Archived |
|---|---|---|---|---|---|
| Project dashboard | `GET /api/projects/{id}/dashboard` | ✅ | ✅ | 404 | ✅ readable |

## What the screens show
The frontend reads the user's role from the project (`myRole`) and the archived flag, and offers only what the API will accept (`features/tasks/permissions.ts`, `ProjectsPage`, `ProjectDetailPage`, `MembersDialog`, `TaskComments`). If the API still refuses, for example because the role changed in another tab, the screen shows the API's message.

| Screen | Owner, active project | Member | Archived project (everyone) |
|---|---|---|---|
| Projects list | Open, Edit, Archive | Open | Open; the owner also gets Restore |
| Project page | Members, Dashboard, Edit, New task, status menus on every task | Members (read-only), Dashboard, status menu only on their own tasks | "This project is archived" note, no New task or Edit, statuses as plain text; the owner gets Restore |
| Members dialog | Member list, Remove, Add member | Member list only | Member list and a note that members can't change |
| Task page | Edit, Delete, status menu, comment box | Status menu if assigned, comment box | Read-only, comment box replaced by a note |
| Comments | Edit and Delete on their own comments only | The same | No Edit or Delete |
| Outsider, any project or task address | "Project not found" / "Task not found", the same page as for a deleted item | | |

## Where each rule is tested
| Area | Backend unit tests | Backend integration tests (real PostgreSQL) | Postman (Newman in CI) | Frontend end-to-end (Playwright in CI) |
|---|---|---|---|---|
| Order of checks (404, 409, 403) | `ProjectAccessTest` (4) | All `*FlowIntegrationTest` classes | Every folder | n/a |
| Projects: owner, member, outsider, archive, restore | `ProjectServiceTest` | `ProjectFlowIntegrationTest`: `membersCanReadButNotChangeTheProject`, `eachUserSeesOnlyTheirOwnProjectsWithTheirRole`, `archivedProjectsAreReadOnlyForEveryone`, `theOwnerCanRestoreAnArchivedProjectAndChangeItAgain` | "Projects & Members" (member edit 403, outsider 404, archive/restore 409) | `owner-flow.spec.ts` (archive and restore), `permissions.spec.ts` (outsider 404) |
| Members: add, remove, owner can't leave, tasks unassigned | `MemberServiceTest` | `ProjectFlowIntegrationTest`: `addingMembersChecksTheEmail`, `theOwnerCantBeRemoved`, `removingAMemberUnassignsTheirTasksInThatProjectOnly` | "Projects & Members" (409, 404, removed member 404) | `owner-flow.spec.ts` (unknown email, add), `permissions.spec.ts` (member can't manage) |
| Tasks: owner manages, assignee changes status | `TaskServiceTest`: `onlyTheOwnerEditsOrDeletesButTheAssigneeMayChangeTheStatus`, `theAssigneeMustBeAProjectMember`, `accessRulesComeBeforeTheVersionCheck` | `TaskFlowIntegrationTest`: `bobMovesHisOwnTaskButCantEditItOrTouchOthers`, `theAssigneeMustBeAMember`, `anArchivedProjectsTasksAreReadOnly` | "Tasks" (member edit 403, other task 403, outsider 404) | `permissions.spec.ts` (status only on own task, no owner controls) |
| Comments: author only, owner included | `CommentServiceTest`: `nobodyElseCanChangeAComment_notEvenTheOwner` | `CommentDashboardIntegrationTest`: `authorsEditAndDeleteOnlyTheirOwnComments`, `commentsOfAnArchivedProjectCantBeEditedOrDeleted` | "Comments & Dashboard" (owner edit/delete 403, outsider 404, archived 409) | `owner-flow.spec.ts`, `permissions.spec.ts` |
| Dashboard | `DashboardServiceTest` | `CommentDashboardIntegrationTest` | "Comments & Dashboard" (outsider 404) | `owner-flow.spec.ts` |
| Stale version | `TaskServiceTest`, `ProjectServiceTest` | `OptimisticLockingIntegrationTest` | "Optimistic locking" | `conflicts.spec.ts` |

The frontend's component tests also check that each screen hides the right controls for each role, against the mock API, which returns the same status codes and messages as the backend (a Phase 4 check confirmed all 25 of the mock's messages match the backend word for word).
