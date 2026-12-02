# RestaurantMS

A restaurant management system with a workspace for every role (reception, waiter, kitchen, cashier and manager) on one shared database. It is a JavaFX desktop app (Java 21, MySQL), plus a browser version that runs the same business rules, so anyone can try it without installing anything.

**Live demo:** https://user-samandar.github.io/RestaurantManagementSystem/ (sign in as any role)

![Waiter's floor plan in the web demo, with an order open for table T-03](docs/assets/screens/web-waiter.png)

## Demo accounts

These accounts work in the web demo, and in the desktop app once you import `demo_data.sql`. They are public on purpose: this is a student project, and the restaurant, its people and its phone numbers are made up.

| Role | Username | Password | Try this |
|---|---|---|---|
| Manager | `demo.manager` | `Manager#2026` | Approve the account waiting under **Staff** (**Workers** in the desktop app), then look at today's revenue |
| Receptionist | `demo.receptionist` | `Receptionist#2026` | Find a table for 4 people tomorrow at 20:00 and book it |
| Waiter | `demo.waiter` | `Waiter#2026` | Open table T-02, order seat by seat, then send the bill |
| Chef | `demo.chef` | `Chef#2026` | Start cooking a ticket and mark it ready |
| Cashier | `demo.cashier` | `Cashier#2026` | Add a tip and take cash, card or check |

A registration waiting for approval is also included: `sevara.i` / `Sevara#2026`. It can sign in once a manager approves it.

In the web demo, your changes are saved in your own browser and reset at midnight, or whenever you press **Reset demo data**. Open the Waiter and the Chef in two tabs to watch an order move between them.

## What each role does

- **Receptionist**: finds free tables for a party size and time (or a walk-in party right now), books guests, edits, cancels or marks no-shows, and checks guests in. A reminder appears 30 minutes before each booking.
- **Waiter**: opens a table, takes the order seat by seat, sees which orders the kitchen has finished ("Ready to serve"), and sends the bill to the cashier.
- **Chef**: works through the kitchen queue from the oldest ticket, with the dishes listed per seat and the waiting time shown. Tickets go from New to Cooking to Ready.
- **Cashier**: sees the bills waiting, prints an itemised check, adds a tip, and takes cash (with change), card or check. Paying frees the table.
- **Manager**: sees revenue, open orders, bills and bookings per branch, plus a seven-day revenue chart and best sellers. The manager approves new staff accounts, edits staff, and sets up branches, tables and the menu.

### How an order moves

```mermaid
flowchart LR
    R["Receptionist<br/>books & checks in"] --> W1["Waiter<br/>opens the table, orders per seat"]
    W1 --> C["Chef<br/>New → Cooking → Ready"]
    C --> W2["Waiter<br/>serves, sends the bill"]
    W2 --> K["Cashier<br/>tip + cash / card / check"]
    K --> F["Table is free again"]
```

If the guests order more after the bill was sent, the new food goes back to the kitchen and the bill returns to the waiter until they send it again. That way the cashier never charges for an unfinished meal.

| Kitchen | Cashier |
|---|---|
| ![Kitchen board with New, Cooking and Ready columns](docs/assets/screens/web-kitchen.png) | ![Cashier taking a cash payment with the receipt beside it](docs/assets/screens/web-cashier.png) |

## Run the desktop app

You need:

- **JDK 21**
- **Maven 3.9+**, or IntelliJ IDEA, which includes Maven
- **MySQL 8** or **MariaDB 10.6+**. The MySQL that comes with XAMPP works.

### 1. Create the database

Import the schema first, then, if you want the demo restaurant, the demo data. In phpMyAdmin, use **Import** with `src/main/resources/db/schema.sql`, then again with `src/main/resources/db/demo_data.sql`. From a terminal in the project folder:

```bash
mysql -u root -p < src/main/resources/db/schema.sql
mysql -u root -p < src/main/resources/db/demo_data.sql
```

The demo data uses times relative to the moment you import it, so the bookings and orders are always "today". To start over, run `DROP DATABASE restaurant_ms;` and import both files again.

### 2. Give the app its own database user

The app only needs to read and change data, so give it nothing more (run this in phpMyAdmin's **SQL** tab or the `mysql` client):

```sql
CREATE USER 'restaurant'@'localhost' IDENTIFIED BY 'restaurant123';
GRANT SELECT, INSERT, UPDATE, DELETE ON restaurant_ms.* TO 'restaurant'@'localhost';
```

`restaurant` / `restaurant123` is what the app uses when nothing else is configured, which is fine on your own laptop. Anywhere else, choose a strong password and pass it in through environment variables:

| Variable | Default |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/restaurant_ms?useSSL=false&allowPublicKeyRetrieval=true` |
| `DB_USER` | `restaurant` |
| `DB_PASS` | `restaurant123` |

### 3. Start it

```bash
mvn clean javafx:run
```

In IntelliJ IDEA, open the project folder (IntelliJ picks up `pom.xml`), then double-click **Maven → Plugins → javafx → javafx:run**. Environment variables go in that run configuration's settings.

Sign in with a demo account, or with one of the two manager accounts that `schema.sql` creates. Those two have simple starter passwords, so change them after the first sign-in under **Workers → Change Password**.

| Manager overview | Cashier |
|---|---|
| ![JavaFX manager overview with revenue cards, a seven-day chart and best sellers](docs/assets/screens/desktop-manager.png) | ![JavaFX cashier screen with the itemised check and payment methods](docs/assets/screens/desktop-cashier.png) |

## How it is built

```mermaid
flowchart LR
    UI["JavaFX dashboards<br/>(controller)"] --> SV["Services<br/>OrderService · ReservationService"]
    UI --> DAO["DAOs<br/>(JDBC, prepared statements)"]
    SV --> DAO
    N["Reminder daemon<br/>ReservationNotificationService"] --> DAO
    DAO --> DB[("MySQL / MariaDB<br/>restaurant_ms")]
```

- **MVC + DAO + service layer.** The dashboards never chain database calls themselves. Every rule that spans several tables lives in `OrderService` or `ReservationService`.
- **Transactions.** Multi-step changes (taking a payment, booking a table, starting an order) run in one transaction through `DatabaseUtil.inTransaction()`. They lock the rows they depend on (`SELECT … FOR UPDATE`), so two cashiers cannot charge the same bill twice and two receptionists cannot book the same table for overlapping times.
- **Responsive screens.** Database work runs on a background thread, and the kitchen and floor screens refresh themselves.

### Rules both versions share

- 10% tax on every bill. Quantities from 1 to 50 per line; parties of 1 to 50 guests; tables with 1 to 20 seats.
- A party keeps a table for 2 hours. Two bookings on the same table must be at least 2 hours apart, and only tables big enough for the party are offered.
- A table is held for a booking from 60 minutes before until 30 minutes after the booked time. A held table cannot be used for walk-ins or new orders until the guests are checked in.
- Each order line keeps the price it was ordered at, so changing the menu never changes an existing order or receipt.
- More food on a finished order sends it back to the kitchen.
- Only empty orders can be cancelled. Paying the bill frees the table.
- Branches, tables and dishes that appear in past orders or bookings cannot be deleted, so the history stays intact. A branch can be deactivated and a dish marked unavailable instead.

### Security

- **Passwords** are stored as salted PBKDF2-HMAC-SHA256 hashes with 600,000 iterations (`PasswordHasher`). Plain-text passwords from the first version still sign in, and are replaced by a hash at that first sign-in.
- **Sign-in** locks for 30 seconds after 5 wrong passwords. Unknown usernames take as long to check as real ones, so the form does not reveal which accounts exist.
- **New accounts** from the Register window stay inactive until a manager approves them.
- **Managers** cannot delete, deactivate or demote themselves, and the last active manager cannot be removed.
- **Input** is validated: usernames are 3 to 30 letters, digits, `.` `_` or `-`; email addresses must be valid; passwords need 8+ characters with at least one letter and one digit. All SQL runs as prepared statements with parameters.
- **Database access** uses its own account with data permissions only (see step 2 above), with credentials from environment variables.

### The web demo (`docs/`)

The website is a static page in `docs/`, served by GitHub Pages (**Settings → Pages → Deploy from a branch → main → /docs**). `assets/core.js` is the browser twin of the Java services: the same limits, rules and error messages, running on a small database in the browser's local storage, with the same all-or-nothing behaviour as a SQL transaction. Passwords are checked with the same PBKDF2 format through the browser's Web Crypto API. The demo restaurant comes from one dataset that generates both `demo_data.sql` and `docs/assets/demo-data.js`.

## Project layout

```
src/main/java/com/restaurant/
├── Main.java          sign-in window: lockout, hash upgrade, routing by role
├── controller/        one dashboard per role, the Register window, Quick Setup, shared UI helpers
├── service/           OrderService, ReservationService, reminder daemon
├── dao/               JDBC data access, plus ReportDAO for the manager's numbers
├── model/             entities and enums
├── util/              DatabaseUtil (connections, transactions), PasswordHasher, InputRules
└── exception/         the project's own exceptions, shown to users as plain messages
src/main/resources/db/
├── schema.sql         database schema (v2)
└── demo_data.sql      optional demo restaurant with one login per role
docs/                  the web demo
```

## Version 2 changes

**Finished**
- Register window for new staff (name, username, email, password with confirmation, role, branch). New accounts wait for a manager's approval.
- Manager overview: revenue today, open orders, bills waiting, bookings, occupied tables, a seven-day revenue chart and best sellers.
- Receptionist: table search by party size and time, walk-ins, check-in, edit, cancel and no-show, customer records, and alerts.
- Waiter: ordering per seat by seat number, the "Ready to serve" list, and sending the bill to the cashier.
- Chef: a kitchen queue with dishes per seat and waiting times, refreshing on its own.
- Cashier: itemised check, tips, cash with change, card and check, and today's payments.
- Quick Setup for managers to add branches, staff, tables and menu items, and a demo-data script.

**Fixed**
- Payments are taken only at the cashier's screen. The waiter's duplicate payment screen was removed, and the waiter now sends the bill.
- Order lines store their price, so menu price changes no longer rewrite old orders and receipts.
- Payments and bookings are protected against double charges and double bookings, as described under Transactions.
- Booking rules: capacity checks, the 2-hour seating window, holds before a booking, and no bookings in the past.
- Times are no longer shifted by the time zone: the forced `serverTimezone=UTC` setting was removed.
- Editing a worker no longer resets their branch. Deleting records that other records depend on is blocked with a clear message.
- The setup instructions now name the database the code actually uses (`restaurant_ms`).

**Security**
- Hashed passwords, sign-in lockout, manager approval for new accounts, input rules, a database account limited to data permissions, and credentials from environment variables.

**Schema v2**
- Unique keys for emails, table numbers per branch, seat numbers per table and one meal per seat per order; a price column on order lines; and indexes for booking times and order status. Migration statements for an existing database are at the end of `schema.sql`.

## Team Friends

Built for Computer Programming 2 at New Uzbekistan University, 2026.

| Member | Role | Built |
|---|---|---|
| Nursulton Tursunqulov | Architect & team lead | Manager dashboard, entry point & routing, database connection |
| Hamidullo Tursunboyev | Front-of-house UI | Waiter and receptionist dashboards |
| Samandar Karimov | Back-of-house & admin UI | Cashier and chef dashboards, Quick Setup (admin) |
| Muhammadaziz Mirzakarimov | Data access layer | Database schema and the DAO classes |
| Shohjahon Abduqahhorov | Domain models & services | Models, enums, exceptions, reservation notifier |

The original repository is [Tursunqulov/RestaurantManagementSystem](https://github.com/Tursunqulov/RestaurantManagementSystem). This copy, with version 2 and the web demo, is maintained by Samandar Karimov.
