# 6. Screen Sketches

Low-fidelity wireframes for the six screens in spec section 10. Buttons in `[brackets]`; `(Owner)` marks controls that are **hidden** for members (the backend still enforces every rule).

## Navigation map

```mermaid
flowchart LR
    login["Login"] <--> register["Register"]
    login -->|success| projects["Projects list"]
    projects --> detail["Project detail<br/>(tasks)"]
    detail --> task["Task detail"]
    detail --> dash["Dashboard"]
    projects --> profile["Profile"]
    profile -->|log out| login
```

Every page except Login and Register is protected: without a token the user is sent to Login.

---

## 1. Login and Register

```
+------------------------------------------+
|                Sign in                   |
|                                          |
|  Email                                   |
|  [ alice@example.com                  ]  |
|  Password                                |
|  [ ••••••••                           ]  |
|  ! Email or password is incorrect        |   <- error from 401
|                                          |
|  [            Sign in               ]    |
|                                          |
|  No account? Create one                  |
|  ● API connected                         |
+------------------------------------------+
```

Register has **Name, Email, Password**. Errors appear under the matching field (from `fieldErrors`). "Email already registered" comes from 409.

---

## 2. Projects list

```
+--------------------------------------------------------------+
| Task Manager                         Projects   Profile      |
+--------------------------------------------------------------+
| My projects                [ Show archived ☐ ] [+ New project]|
|                                                              |
| +----------------------+ +----------------------+            |
| | Website redesign     | | Mobile research      |            |
| | Owner · 4 members    | | Member · 3 members   |            |
| | [Open] [Edit] [Archive]| [Open]               |            |
| +----------------------+ +----------------------+            |
|                                                              |
| (empty state) You have no projects yet. [+ Create one]       |
+--------------------------------------------------------------+

New / Edit project (dialog)
+-----------------------------------+
| Name        [                   ] |
| Description [                   ] |
|             [                   ] |
|          [Cancel]  [Save]         |
+-----------------------------------+
```

`[Edit]` and `[Archive]` are only shown to the owner. Archive asks for confirmation. On an archived project the owner sees `[Restore]` instead (D-47).

---

## 3. Project detail (tasks)

```
+--------------------------------------------------------------------+
| Task Manager                               Projects   Profile      |
+--------------------------------------------------------------------+
| Website redesign            ARCHIVED (badge if archived)           |
| Owner: Alice · Members: Alice, Bob, Dana    [Members] [Dashboard]  |
+--------------------------------------------------------------------+
| Search [ title...      ]  Status [All ▾]  Priority [All ▾]         |
| Assignee [Anyone ▾]  Sort [Newest ▾]               [+ New task]    |  (Owner)
+--------------------------------------------------------------------+
| View: (•) List  ( ) Board                                          |
|                                                                    |
| Title                 Status          Priority  Assignee  Due      |
| Fix login bug         [IN_PROGRESS ▾] HIGH      Bob       Dec 02 ⚠ |  <- overdue
| Write user guide      [TODO ▾]        MEDIUM    —         Dec 20   |
| Set up CI             DONE            LOW       Alice     —        |
|                                                                    |
|            « Prev   Page 1 of 3   Next »                           |
+--------------------------------------------------------------------+

Board view (same filters)
+--------------+  +---------------+  +--------------+
| TODO (4)     |  | IN_PROGRESS(2)|  | DONE (7)     |
| [card]       |  | [card]        |  | [card]       |
| [card]       |  |               |  |              |
+--------------+  +---------------+  +--------------+
```

- The status dropdown is enabled only for the owner and the task's assignee; for others it's plain text.
- Members panel (`[Members]`): list of members; owner sees `[Add by email]` and `[Remove]`.
- States: loading spinner, empty ("No tasks match these filters"), error banner with retry.

---

## 4. Task detail

```
+--------------------------------------------------------------+
| ← Website redesign                                           |
+--------------------------------------------------------------+
| Fix login bug                                      [Edit] [Delete]  (Owner)
|                                                              |
| Status    [IN_PROGRESS ▾]      Priority  HIGH                |
| Assignee  Bob                  Due date  2026-12-02 (overdue)|
| Created   Dec 01, 10:12        Updated   Dec 03, 16:40       |
|                                                              |
| Description                                                  |
| The login form accepts empty passwords...                    |
+--------------------------------------------------------------+
| Comments (2)                                                 |
|  Alice · Dec 01 10:15                                        |
|  Can you look at this today?                                 |
|  Bob · Dec 01 11:02 · edited               [Edit] [Delete]   |  (own comments only)
|  On it.                                                      |
|                                                              |
|  [ Write a comment...                              ]         |
|                                             [Comment]        |
+--------------------------------------------------------------+
```

Edit opens a form with Title, Description, Assignee (members only), Priority, Due date. Delete asks for confirmation and mentions that comments are deleted too.

---

## 5. Dashboard

```
+--------------------------------------------------------------+
| Website redesign · Dashboard                                 |
+--------------------------------------------------------------+
|  +---------+   +-------------+   +---------+                 |
|  | TODO    |   | IN_PROGRESS |   | DONE    |                 |
|  |   4     |   |     2       |   |   7     |                 |
|  +---------+   +-------------+   +---------+                 |
|                                                              |
| Overdue (2)                     Assigned to me (3)           |
|  Fix login bug   Dec 02  Bob     Write user guide  Dec 20    |
|  Update docs     Nov 30  —       Fix login bug     Dec 02 ⚠  |
|                                  Review PR         —         |
+--------------------------------------------------------------+
```

Each task links to its detail page. Empty sections say "Nothing overdue" / "Nothing assigned to you".

---

## 6. Profile

```
+------------------------------------------+
| Profile                                  |
|                                          |
| Name     Alice Martin                    |
| Email    alice@example.com               |
| Member since  Dec 01, 2026               |
|                                          |
| [ Log out ]                              |
+------------------------------------------+
```

---

## Mobile layout (under 600 px)
- Header stacks: app name on top, navigation below.
- Project cards become one column.
- The task table becomes a list of cards (title, status, priority, due date); filters collapse behind a `[Filters]` button.
- The board view scrolls horizontally, one column at a time.

## Accessibility checklist
- Every input has a visible `<label>`; errors are linked to their field and announced (`role="alert"`).
- All actions work with the keyboard; focus is always visible.
- Status is shown by text, not only colour (e.g. "overdue" label next to ⚠).
- Dialogs trap focus and close with Esc.
