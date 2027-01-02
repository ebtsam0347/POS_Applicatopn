# Urban Grid POS

Point of sale with double-entry accounts for Urban Grid. One Spring Boot app
(Java 25) + PostgreSQL 17 + a React app, served by Caddy over HTTPS.

Plan: *POS + Double-Entry Accounts — plan* (Claude doc). Design: *POS design directions* canvas.

**Done so far**
- Phase 1: sign-in, roles and permissions, users, branches, shop settings, activity log,
  idle screen lock, manager approval at the till.
- Phase 2: products with size/colour variants, automatic EAN-13 barcodes and SKUs, price
  history, barcode label printing (50 × 30 mm), Excel import, Shopify product import,
  categories, customers, suppliers, salesmen.
- Phase 3: double-entry accounting core — chart of accounts (56 accounts for a garments
  shop), journal where debits must equal credits (checked by the app and again by the
  database), manual vouchers, reversals, monthly closing, payment methods mapped to
  accounts, ledger with running balance, trial balance, CSV export.
- Phase 4: inventory per branch — purchases (GRN) at weighted average cost, stock that can't
  go below zero (rows locked so two tills can't sell the last piece twice), opening stock,
  damage and corrections, stock counts by scanning with manager approval, returns to
  suppliers, supplier payments, what we owe each supplier with statements. Every one posts
  to the accounts automatically.

## What you need

| For | Install |
| --- | --- |
| Running the shop (simplest) | Docker Desktop |
| Developing | JDK 25, Maven 3.9+, Node 22, Docker Desktop (for PostgreSQL and the tests) |

## First start on the shop PC (going live)

1. Install **Docker Desktop**, turn on *Start Docker Desktop when you sign in*, and start it.
2. Copy the `pos-app` folder to the shop PC and double-click **`prod-setup.bat`**. It:
   - creates `.env` with a random database password and a first-start admin password, and sets the site address to this PC's network address (e.g. `https://192.168.1.10`);
   - builds and starts the database, the backend and the web server (HTTPS) with `docker compose`. The first time takes several minutes. Everything restarts by itself after a power cut once Docker Desktop is running;
   - schedules the nightly backup at 02:00 (Task Scheduler, *Urban Grid POS backup*);
   - copies the HTTPS certificate to `deploy\caddy-root.crt`.
   Progress is in `logs\prod-status.txt`.
3. Open `deploy\FIRST-LOGIN.txt` for the address and the first admin password, sign in, choose your own password, then delete that file.
4. **On every till** (and on this PC), install `deploy\caddy-root.crt` once: double-click → *Install Certificate* → *Local Machine* → *Place all certificates in the following store* → *Trusted Root Certification Authorities*. Then open the site address in Chrome.
5. Work through **Admin → Go-live checklist**.

New code: double-click **`prod-update.bat`** (backup first, then rebuild and restart; data stays). Backup now: **`prod-backup.bat`**.

Ports 80 and 443 must be free (stop IIS or another web server). The database is not reachable from the network; only the web server is. The sign-in keys are created on the first start in a Docker volume; losing them only signs everyone out.

## Developing

```powershell
docker compose up -d postgres                     # database only (needs DB_PASSWORD in .env)
cd backend
$env:DB_PASSWORD="<same as .env>"; $env:POS_COOKIE_SECURE="false"; $env:POS_BOOTSTRAP_ADMIN_PASSWORD="FirstStart2026"
mvn spring-boot:run                               # http://localhost:8080, API docs at /swagger-ui.html
cd ..\frontend
npm install
npm run dev                                       # http://localhost:5173 (calls /api → :8080)
```

Tests (Docker must be running; they start their own PostgreSQL):

```powershell
cd backend; mvn test
cd ..\frontend; npm run typecheck; npm run lint; npm run build
```

## Products

- **Add product**: article code, name, price, sizes and colours. One barcode is made per
  size/colour (EAN-13 starting 20, the in-store range). Supplier barcodes can be typed in instead.
- **Barcode labels**: search items, set copies, Print. In the print window pick the label
  printer, paper 50 × 30 mm, margins none.
- **Import**: download the Excel template, fill one row per size/colour, *Check file*, then
  *Import now*. Running the same file again updates instead of doubling.
- **Shopify**: Shopify admin › Settings › Apps › Develop apps › create an app with the
  `read_products` scope, copy the Admin API token into `.env` (`POS_SHOPIFY_SHOP_DOMAIN`,
  `POS_SHOPIFY_ACCESS_TOKEN`), restart, then Import products › From Shopify › Check › Import now.

## Stock

- **First time**: Stock › Adjustments › New adjustment › kind *Opening stock*: scan each item,
  enter quantity and cost per piece. This posts Inventory against Opening balance equity.
- **Receive goods**: Stock › Purchases › Receive goods. Adds stock, updates the average cost, and
  records what you owe the supplier (due date from the supplier's payment terms).
- **Damaged or missing pieces**: Adjustments › New adjustment with a negative quantity.
- **Stock count**: Stock counts › Start a count, scan every piece (each scan adds one, or type
  the number), then a manager approves; only counted items are adjusted.
- **Pay a supplier**: Supplier payments › Pay, or open the supplier in *What we owe*.
- The Inventory account always equals the stock valued at average cost (a test checks this).

## Accounts

- **Journal › New voucher** for anything not posted automatically: rent, salaries, owner's
  drawings, opening capital. Each line is a debit or a credit; Post is enabled only when they match.
- **Mistakes are reversed, never edited.** Open the entry › Reverse › give a reason. The
  original stays, marked reversed, and a mirror entry is posted today.
- **Months**: close a month after checking it; nothing can be posted into a closed month.
  Only an admin can reopen one.
- **Payment methods**: choose which account cash, card, JazzCash, Easypaisa and bank
  transfers go to. The till (phase 5) uses this.
- Fiscal year starts in July (setting `accounting.fiscal-year-start-month`).

## Backups

`scripts\backup.ps1` dumps the database to `backups\`, keeps 30 days, and can copy to
a USB drive (`-UsbFolder E:\POS-Backups`) and to the cloud (set `BACKUP_RCLONE_REMOTE`
in `.env`; use an rclone *crypt* remote so the copy is encrypted).

`prod-setup.bat` schedules it nightly at 02:00 (with `BACKUP_USB_FOLDER` from `.env`, if set). To do it by hand:

```powershell
$a = New-ScheduledTaskAction -Execute "powershell.exe" -Argument "-NoProfile -ExecutionPolicy Bypass -File `"$PWD\scripts\backup.ps1`" -UsbFolder E:\POS-Backups"
Register-ScheduledTask -TaskName "Urban Grid POS backup" -Action $a -Trigger (New-ScheduledTaskTrigger -Daily -At 2am)
```

Restore (replaces all data): `.\scripts\restore.ps1 -File .\backups\pos_YYYY-MM-DD_HHMM.dump`.
Also keep a copy of `.env` somewhere safe (it holds the database password). Test a restore once a month.

## Roles

| Role | Can do |
| --- | --- |
| Admin | Everything |
| Manager | Sales, returns, voids, big discounts, stock, reports, see users |
| Cashier | Own shift, sell, take payment, customers |
| Stock keeper | Products, suppliers, purchases, stock |
| Accountant | Accounts, payments, receipts, financial reports |

Admins can make new roles from any permissions (Administration › Roles & permissions).

## Rules the code keeps

- Every API call needs a permission (`@RequirePermission`); every screen hides what the user can't do.
- Nobody changes their own roles; the last active admin can't be disabled.
- 5 wrong passwords lock an account for 15 minutes; 20 tries per device per 5 minutes.
- Sign-in tokens last 15 minutes; the refresh token is an httpOnly cookie that rotates
  every time. A copied refresh token signs that user out everywhere.
- Changing a user's roles, branches, password or status signs them out.
- Everything important goes to the activity log, which can't be edited.

## Quick start for development (Windows)

Double-click `dev-start.bat`. It picks a JDK 25/26 (Maven uses `JAVA_HOME`, not the `java` on PATH),
builds backend and frontend, starts a dev database in Docker (port 55432), the backend (port 18090)
and Vite on http://localhost:5173. Progress is in `logs\status.txt`. First sign-in: `admin` / `FirstStart2026`
(you must choose a new password). Docker Desktop must be running.

## Till (phase 5a)

Open **Sales → Till** (or `/pos`). Start a shift with the cash in the drawer, then scan items (F2),
take payment (F8; cash, card, wallets, bank transfer, on account, or split) and the 80 mm receipt prints.
Discounts above the cashier limit (Shop settings) need a manager to approve at the till.
**Shift & cash** shows the X report, records cash in/out (petty expenses, bank deposits) and closes the
shift with a cash count; any shortage or excess is posted to Cash short / Cash over.
Every bill posts: Dr cash/card/wallet/receivable, Dr discounts, Cr sales; Dr cost of goods sold, Cr inventory.
Run all backend tests with `dev-test.bat` (Docker Desktop must be running).

## Returns, voids, credit notes, customer payments (phase 5b)

- **Return / exchange**: in the till press **Return**, scan the receipt barcode (or type the bill number), choose the
  pieces and refund as a **credit note** (exchange or later visit), **cash** from the drawer, or **off the customer's
  account**. Refunds are what the customer actually paid (their share of discounts); pieces sold on account and not yet
  paid for can only come off the account. Bills older than
  `sales.return-days` (default 7) need a manager. A credit note is spent in the till with the *Store credit note* method.
- **Void**: a whole bill can be voided from **Bills** while its shift is open and nothing was returned from it;
  cashiers need a manager's approval. Stock goes back and the journal entry is reversed.
- **Take payment**: customers who bought on account pay towards it at the till (cash counts in the drawer).
- **Hold (F4) / Held**: park a bill while serving another customer and recall it later (kept on this computer).

## Reports (phase 6)

Sidebar → **Reports**. Nothing is stored for reports; every figure is worked out from bills, returns and the journal when the page opens.

- **Sales report** (`reports.sales.read`) — `/reports/sales?from&to`: net sales (bills less returns), gross profit and margin, average bill, returns and voids; net sales by day (or by hour for one day), busy hours, payment methods, top items, categories, salesmen with commission, cashiers with cash short/over. Voided bills count nowhere.
- **Profit & loss** (`accounting.reports.read`) — `/reports/profit-and-loss?from&to[&branchId]`: from the posted journal. Sales = income accounts except 4300 (returns and discounts show as negatives), cost of sales = accounts under 5000, other income = under 4300, expenses = the rest. Gross profit and net profit underneath.
- **Balance sheet** (`accounting.reports.read`) — `/reports/balance-sheet?asOf[&branchId]`: assets, liabilities, equity, with profit not yet closed into retained earnings shown under equity. It must balance; a red tag means a bug.
- **Stock report** (`reports.stock.read`) — stock at cost and at selling price by category, and items not sold for N days.
- **Customers who owe** (`reports.sales.read`) — balances of the customer receivable account per customer, with credit limit, last bill and last payment.

`branchId=0` means all branches and needs `branches.all`. Every page exports to CSV; the two statements also print on A4.

## Starting on the system and closing a year (phase 7)

1. **Admin → Go-live checklist** lists what is left: shop details on receipts, staff logins, products with prices, opening stock, opening balances, books balancing, a practice sale.
2. **Opening stock**: count the shop and enter it under Stock → Adjustments → new (kind *Opening*), so pieces and cost agree.
3. **Accounts → Opening balances** (`accounting.opening.write`): cash, bank, wallets and other accounts; what you owe each supplier; what each customer owes. It posts one entry; the difference lands in *Opening balance equity*. Stock, receivables and payables can't be typed in as plain accounts here. When every opening figure is in, **Move to capital** empties Opening balance equity into Owner's capital.
4. **Accounts → Year-end close** (`accounting.year-end.close`, admin by default): once a financial year has ended (start month in Shop settings, July by default), *Close year* posts one entry on the last day that empties income and expense accounts into Retained earnings and owner's drawings into capital, then locks every month of the year. Profit & loss for that year still shows its figures (closing entries are left out of it); the balance sheet shows the profit under Retained earnings. *Undo* reverses it after the year's last month is reopened.

## Online store: Shopify sync (phase 8a)

The POS is the master for stock. Turn it on under **Online store → Shopify sync** (`online.sync.manage`):

1. In Shopify admin: Settings → Apps → Develop apps → create an app with Admin API scopes `read_products, read_inventory, write_inventory, read_orders, read_locations`; install it and copy the access token.
2. Put `POS_SHOPIFY_SHOP_DOMAIN` and `POS_SHOPIFY_ACCESS_TOKEN` in `.env` (dev-start reads them from there too) and restart.
3. Import products once (Products → Import → Shopify) so each POS variant knows its Shopify variant.
4. On the sync page choose the Shopify location, switch the sync on and save.

What runs (outbound calls only; the shop PC needs no public address):
- **Stock push, every minute**: for every linked variant, shelf stock of the online branch less what open online orders hold, sent only when it changed. Full re-send at 03:40 every night, or with *Re-send all stock*.
- **Order pull, every 2 minutes**: orders changed since the last pull. A new order is *To pack* and holds its stock. When Shopify marks it fulfilled it becomes a sale (`<BRANCH>-WEB-000001`): stock out at average cost; Dr Courier COD receivable (cash on delivery) or Payment gateway receivable (paid online), Dr Discounts allowed, Cr Sales, Cr Delivery charges income; Dr COGS / Cr Inventory. Cancelled before delivery frees the stock. Cancelled or fully refunded after delivery (refused at the door, returned) brings the stock back at its sale cost and turns the sale around through Sales returns.
- Orders delivered before the sync was first switched on are ignored; open orders from the week before are picked up. A Shopify order id is stored once, so a repeated pull never makes a second sale. An order whose step failed (no stock, closed month, item not in the catalog) shows under *Needs a look* and is retried on the next pull.


**COD and payouts (8b)** — Online store → COD and payouts. Delivered cash-on-delivery orders wait on *Courier COD receivable*, paid-online orders on *Payment gateway receivable*. When a courier remits (or a gateway pays out), tick the orders it covers, enter what it kept as charges and the account the money came into: Dr that account, Dr Courier charges / Gateway fees, Cr the receivable for the orders' total. An order is paid for once. The page shows what is still owed and what has waited more than 7 days.

The **Sales report** adds online orders delivered in the period (by delivery date, less returns; delivery charges shown on their own): net sales and profit for Shop and Online side by side, plus open orders and unpaid COD and payouts.

## Loyalty points, WhatsApp receipt, online stock at the till (phase 10a)

- **Loyalty** (Shop settings → Loyalty points; off by default): a bill with a customer earns *points per Rs 100* of its total. At the till, with the customer picked, the cashier types how many points to use (at least the minimum); each point takes *point value* rupees off the bill as a discount (Discounts allowed). Points are the customer's own, so they don't count against the cashier's discount limit. A return takes back the points its share of the bill earned; a void undoes everything the bill did. The receipt shows points used, earned and the balance. A manager can add or take off points (`POST /sales/customers/{id}/loyalty`).
- **WhatsApp receipt**: after a sale, and on any bill under Bills, *WhatsApp* opens WhatsApp with the receipt typed in for the customer's number (or one typed in). Nothing is sent until the cashier presses send.
- **Online orders at the till**: pieces held for online orders not yet packed can't be sold at the counter (the shelf would run out before the parcel is packed). A manager (`online.orders.write`) can allow it at the till.

## Branches and stock transfers (phase 10b)

- Add a shop under **Admin → Branches** and give staff access to it under **Users** (owner, manager and accountant roles see every branch). Each user signs in to their default branch; someone with more than one branch switches at the bottom of the sidebar (`POST /auth/branch` starts a new session for that branch). Sales, stock, shifts and journal lines always land in the branch you are working in.
- **Stock → Transfers** (`inventory.transfers.write` to send and receive): *Send stock* takes pieces out of your branch at average cost into *Inventory in transit* (`<BRANCH>-TRF-000001`). The receiving branch counts them in (*Receive*): pieces go into its stock at the same cost; any piece that didn't arrive is written off there as *Stock shortage*. The sender can *Cancel* a transfer still on the way; the stock comes back and the entry is reversed.

## Selling when the server can't be reached (phase 10c)

If a till loses the server (network down, or the shop PC restarting) while the till page is open, it keeps selling:
- Scanning uses the till's own copy of the catalog (refreshed every 30 minutes while online).
- *Pay* keeps a cash, card or wallet sale in the browser with the time it happened and an offline number (`OFF-<user>-0001`); the receipt prints with that number. Credit notes, on-account, points and manager approvals need the server and wait.
- A bar under the header shows the till is offline and how many sales are waiting. Every 20 seconds (and when Windows reports the network back) the till sends them, oldest first. Each keeps its idempotency key, so a sale that reached the server before the answer was lost is never booked twice. It is booked at the time it happened, in the open shift, even if the system thought the stock had run out.
- The shift can't be closed while sales are waiting. A sale the server refuses (e.g. its month was closed) stays in the list with the reason; it can be removed after entering it again by hand.
- Don't reload the till page while offline: signing in needs the server. Offline sales older than a week are refused.
