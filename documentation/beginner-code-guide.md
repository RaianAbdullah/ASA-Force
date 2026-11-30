# Read ASA-Force one step at a time

This guide follows `DRAFT 1 (2521802) revised red.docx`. The project still uses
Spring Boot, React and Expo. These libraries handle jobs that should not be
replaced with homemade security code. Start with one feature, then follow its
request from the screen to the database.

## The three parts

- `apps/web/src`: the website. A page shows inputs and buttons in a browser.
- `apps/mobile/app`: the phone screens. Expo uses the folder names to organise navigation.
- `backend/src/main/java/com/asa/workforce`: the server. It checks requests and saves data.

Both clients call the same backend. Hiding a button is useful for the interface,
but the backend must still check whether the signed-in person may do the action.

## Five terms used in the backend

1. **Controller:** receives an HTTP request and sends a response.
2. **Request DTO:** describes the fields the client is allowed to submit.
3. **Service:** checks the business rules and performs the task.
4. **Repository:** reads or writes database records.
5. **Entity:** represents a stored record, such as an employee or a schedule.

For example, an approval starts in `AdminController`, runs in `AdminService`,
and saves an `Employee` through `EmployeeRepository`.

## Registration and approval — dissertation section 4.2

Start with `auth/service/AuthService.java` in the backend.

1. `register()` checks the submitted details and saves a hashed password.
2. The account starts as `PENDING_VERIFICATION`.
3. `verifyOtp()` checks the verification code and changes the account to `PENDING_APPROVAL`.
4. An authorised reviewer chooses an active department.
5. `admin/controller/AdminController.java` checks the reviewer's role and gets their signed-in identity.
6. `admin/service/AdminService.java` saves the department, `ACTIVE` status, reviewer ID and review time.

On mobile, the pending account list is in `apps/mobile/app/(admin)/index.tsx`.
The approval dialog requires a department before it calls `adminApi.approve()`.
The corresponding HTTP request is in `apps/mobile/services/api.ts`.
The server remains responsible for checking that the department is active.

## Passwords — section 4.3

Read `AuthService.login()` in this order:

1. Find and lock the employee record for this login update.
2. Reject the request while the account is temporarily locked.
3. Ask BCrypt to compare the entered password with the stored hash.
4. If it is wrong, save the failed-attempt count. Five failures cause a 30-minute lock.
5. Check that the account status permits access.
6. Clear earlier failures and create the login session.

`@Transactional` groups database work. The `noRollbackFor` setting on this method
is important: an expected failed login must not undo the saved failed-attempt count.

`forgotPassword()` and `resetPassword()` handle password recovery. A reset code
has an expiry and can be used only once. The database stores its hash. A completed
reset invalidates older sessions. Real message delivery needs provider configuration.

## Sessions — section 4.4

An **access token** is sent with protected requests. A **refresh token** gets a new
access token when needed. They have different purposes.

- `security/JwtService.java` creates and validates signed access tokens using a library.
- `security/JwtAuthFilter.java` checks the token and the current account on incoming requests.
- `security/RefreshTokenService.java` replaces a used refresh token and revokes the old one.
- Reusing a revoked refresh token revokes its login chain. Separate logins have separate chains.

The browser keeps the access token in memory. Its refresh token is in an HttpOnly
cookie. The browser's `restoreBrowserSession()` shares one renewal between waiting
requests and uses a browser lock when available to coordinate tabs.

The native mobile app uses SecureStore. Its `silentRefresh()` shares one renewal
between waiting requests. Do not move credentials to ordinary browser storage to
make the code shorter.

## Permissions — section 4.5

`config/SecurityConfig.java` sets the general request rules.
`@PreAuthorize` adds a rule to a particular operation. Services also check the
record being requested, such as whether an employee belongs to the manager's department.

Read `apps/web/src/App.tsx` for the website's screen rules:

- `GuestRoute` shows sign-in and registration pages.
- `ProtectedRoute` checks the local session before displaying a signed-in page.
- `PasswordChangeRoute` allows the required password-change screen.

These screen checks help navigation. They do not replace server permissions.

## Schedules and attendance — section 4.6

Start with `schedule/service/ScheduleService.java`. It saves the assigned week,
working days, shift start and shift end.

Then read `attendance/service/AttendanceWindow.java`. It uses ordinary checks:

1. Is there a schedule?
2. Is today a working day in that schedule?
3. Is the date inside that schedule's week?
4. Has the check-in window opened?
5. Has the shift already ended?

The opening and closing times are included. The default opening is ten minutes
before the shift. `AttendanceService` separately applies the 15-minute late grace period.

`GeofenceService` uses the Haversine formula to calculate the distance from the
office. Each part of the calculation has a named variable. This calculation checks
submitted coordinates; it does not prove that GPS data is genuine.

`apps/mobile/services/location.ts` asks the device for its location.
`apps/mobile/services/api.ts` sends it to the backend. The backend records time
and makes the attendance decision.

## Leave and attachments — section 4.7

`vacation/service/VacationService.java` checks leave dates and balance, saves the
request, and handles the department and final review stages. Its primary-role
branching is still the behaviour described as a limitation in the dissertation.

`message/service/MessageService.java` checks who can read a message before returning
its attachment. `AttachmentValidator.java` checks file size and content:

- file headers for supported images;
- basic PDF content restrictions;
- valid text;
- the contents and expanded size of Word and Excel ZIP files.

These checks are not an antivirus scan. They do not establish that every accepted
file is harmless.

## How to read a web or mobile screen

Read the file in this order:

1. **Imports:** the libraries and other files it needs.
2. **State:** values the screen remembers, such as a selected department.
3. **Queries:** requests that load information from the backend.
4. **Event functions:** work done when a person presses a button.
5. **Returned JSX:** the controls displayed on screen.
6. **Styles:** the colours, spacing and layout.

`useQuery` loads and caches data. `useMutation` sends a change and handles its
success or failure. `async` and `await` let a function wait for a network request
without freezing the screen. `try` and `catch` handle a failed operation.

## Reading order for your demonstration

1. Approval controller and service.
2. Password comparison and lockout in `AuthService`.
3. Refresh rotation in `RefreshTokenService`.
4. Attendance window and distance calculation.
5. Attachment permission and validation.
6. The matching web and mobile screens.

Take fresh screenshots after reviewing these edits. Some variable names and line
numbers changed. The Word document has not been changed during this code refactor.
The paper's example using `emp` now corresponds to `employee` in the service code.
Also, the actual geofence method is `isInsideGeofence()`: the paper's mention of
`isWithinGeofence()` should be corrected before submission.

## What remains future work

Nafath integration, government identity verification, independent security review,
controlled user studies, live SMS-provider validation and real-device GPS evaluation
must not be described as completed by this readability refactor. Automated test
results also do not prove that those studies or integrations have happened.

## Smaller files to read first

The login method in `AuthService.java` calls five small steps in order:
`checkLoginLock`, `checkPassword`, `checkAccountStatus`, `clearLoginFailures`,
and `createLoginSession`. The transaction stays on `login`, so a failed password
attempt is still saved when the method reports an error.

On the web, `EmployeeNotesDialog.tsx` handles reading and saving employee notes.
`Employees.tsx` opens that dialog and passes the employee ID and display name.
Closing the dialog clears its temporary form values.

On mobile, `components/admin/ApprovalDialog.tsx` handles the department choice.
The admin screen sends the approval request. `adminHomeStyles.ts` contains the
colours and layout, so they do not interrupt the screen's logic.
