# xTrack: full build specification (paste into Google AI Studio, Android mode)

Build a native Android app called "xTrack" in Kotlin with Jetpack Compose. It is a single place to log money, lending/borrowing, things to buy, to-dos and reminders by voice or typing. AI only categorises what I say and returns commands; the app executes them after I confirm. Follow every section below. Where something is unspecified, choose the simplest option that respects the rules in section 1.

---

## 1. Non-negotiable rules
1. LOCAL FIRST. Room (SQLite) is the single source of truth. Do NOT use Cloud Firestore or Firebase Auth. Firebase is used ONLY for Firebase AI Logic (Gemini) with App Check.
2. WORKS OFFLINE. With no internet I can create, edit and delete everything manually through forms in every section. Only AI categorisation needs internet.
3. INBOX FIRST. Every typed or spoken input is saved immediately as an InboxItem (UNPARSED) before any AI call. If AI fails (offline, timeout, quota, invalid JSON), the item stays safe and is retried automatically. Nothing is ever lost because of AI.
4. AI NEVER WRITES TO RECORDS. AI output is a proposal. Only my tap on Confirm writes records.
5. AI is a replaceable detail: all AI access goes through one interface `CommandParser` so the app logic never depends on Gemini directly. Do not build a provider-switching UI.
6. Input language is Hinglish in Roman script plus English. Amounts like 20k, 2 lakh, 1.5 lakh, 5,500, "paanch hazaar" must work. Money is stored as integer paise, currency INR, shown in Indian grouping (1,00,000).
7. App lock with fingerprint/PIN. Light and dark theme.
8. Never crash on AI or network failure. Show a clear, friendly state instead.

---

## 2. Design system (shadcn/ui look, built in Compose)
Build a small reusable component library in `ui/components` that mimics shadcn/ui: clean, neutral, high-contrast, thin borders, soft radius, minimal shadow, lots of whitespace. Do not use default colorful Material surfaces; wrap Material 3 and override everything with these tokens.

**Tokens (light / dark)**
- background: #FFFFFF / #09090B
- foreground: #09090B / #FAFAFA
- card: #FFFFFF / #09090B (card is separated by a 1dp border, not a fill)
- border and input: #E4E4E7 / #27272A
- muted (subtle fills): #F4F4F5 / #27272A
- muted-foreground (secondary text): #71717A / #A1A1AA
- primary: #18181B / #FAFAFA, primary-foreground: #FAFAFA / #18181B
- secondary and accent: #F4F4F5 / #27272A
- destructive: #EF4444 / #F87171
- ring (focus): #A1A1AA / #52525B
- semantic: income and "they owe me" green #16A34A / #22C55E; expense uses normal foreground text with a minus sign; "I owe" and over-budget red; near-budget amber #D97706 / #F59E0B.
- COLOR RULES FOR MONEY: "Spent" and expense amounts use normal foreground color with a minus sign, NEVER red. Green only for money received or "they owe me". Red only for "I owe" and over-budget. Amber for near-budget and due-soon warnings.
- If I attach screenshots of screens, match their layout and look exactly; they take priority over text descriptions.
- chart palette: five neutral-leaning tones plus one accent per category (zinc scale, blue #3B82F6, green, amber, rose, violet).

**Shape and type**
- Radius: 8dp default, 12dp for cards and sheets, full for badges and avatars.
- Font: Inter (or Geist) via downloadable fonts. Sizes: title 20 semibold, section 16 semibold, body 14, caption 12 muted. Numbers use tabular figures.
- Spacing scale 4/8/12/16/24. Screen horizontal padding 16dp. Minimum touch target 48dp.
- Icons: Lucide-style line icons (1.5dp stroke), 20dp.

**Components to build (names are suggestions)**
- XButton: variants default, secondary, outline, ghost, destructive; sizes sm, md, lg, icon. Pressed state = slight opacity/bg change, no ripple flash.
- XCard (border + radius, header/content/footer slots), XBadge (default, secondary, outline, destructive, success), XInput and XTextarea (1dp border, focus ring, label above, helper/error text below), XSelect (opens a bottom sheet list), XSwitch, XCheckbox, XTabs (underline or segmented "pill" style), XSegmentedControl, XProgress (thin 6dp bar), XSkeleton (shimmer placeholder), XSeparator.
- XSheet: bottom sheet with drag handle, rounded top 12dp, scrim 50%. Used for all add/edit/review/filter actions (this is the shadcn Sheet/Drawer).
- XDialog: centered confirm dialog for destructive actions.
- XToast: small bottom toast (like Sonner) with optional "Undo" action, auto-dismiss 4 s.
- XEmptyState: icon, title, one-line description, one primary button.
- Transitions: 150-200 ms fade/slide, bottom sheets spring in, list items animate on add/remove. Respect "reduce motion".

---

## 3. High-level design (HLD)
```
 UI (Compose screens, ViewModels, StateFlow)
        |
 Domain (use cases: CaptureInput, ReviewCommands, ConfirmCommands, ... )
        |
 +--------------+---------------------+------------------+
 | Data (Room)  | AI (CommandParser)  | Platform         |
 | DAOs, repos  | GeminiParser via    | WorkManager,     |
 |              | Firebase AI Logic,  | AlarmManager,    |
 |              | RuleParser fallback | Notifications,   |
 |              |                     | Biometric, Speech|
 +--------------+---------------------+------------------+
```
- Pattern: MVVM + unidirectional data flow, single Activity, Navigation Compose, Hilt (or manual DI) for injection.
- Layers: `ui`, `domain`, `data`, `ai`, `platform`. UI never touches DAOs directly.
- Background work: WorkManager for Inbox retry (constraint: network connected, exponential backoff, longer backoff on quota/429), daily budget check, backup export. AlarmManager exact alarms for reminders, rescheduled after reboot (BOOT_COMPLETED receiver).
- Connectivity: observe network state; show a subtle "Offline" badge on Home. Offline never blocks any manual action.
- Security: FLAG_SECURE on windows (hides content in recents), BiometricPrompt with device-credential fallback, no analytics, no data leaves the phone except the text sent for AI categorisation.

---

## 4. Low-level design (LLD)

### 4.1 Entities (Room)
- Account(id, name, type[BANK|CASH|UPI|CREDIT_CARD], openingBalancePaise, archived)
- Category(id, name, icon, colorHex, kind[EXPENSE|INCOME], isDefault)
- Transaction(id, type[EXPENSE|INCOME|TRANSFER], amountPaise, accountId, toAccountId?, categoryId?, personId?, payee?, note?, dateEpochDay, createdAt, sourceInboxId?)
- ExpenseItem(id, transactionId, name, amountPaise)  // line items; if present, sum must equal the transaction amount, otherwise show a mismatch warning in the review screen
- Person(id, name, aliases)
- LedgerEntry(id, personId, kind[LEND|BORROW|REPAY_RECEIVED|REPAY_PAID], amountPaise, accountId, dateEpochDay, note?)
- RecurringRule(id, title, amountPaise, accountId, categoryId, frequency[MONTHLY|WEEKLY|YEARLY], dayOfMonth/dayOfWeek, nextDueEpochDay, active)
- BuyItem(id, name, dueType[TODAY|WEEK|MONTH|DATE|NONE], dueEpochDay?, done, createdAt)
- Todo(id, title, dueEpochDay?, done, createdAt)
- Reminder(id, title, epochDay, timeOfDay, repeat[NONE|MONTHLY|YEARLY], note?, done, notifyDayBefore=true)
- Budget(id, categoryId, monthlyLimitPaise)
- InboxItem(id, rawText, inputType[VOICE|TEXT], status, errorCode?, parsedJson?, attempts, createdAt, updatedAt)
- Indexes on Transaction(dateEpochDay, categoryId, accountId, personId) and InboxItem(status).

### 4.2 Money math
- Account balance = openingBalance + credits - debits.
  - Credits: INCOME to account, TRANSFER into account, REPAY_RECEIVED, BORROW.
  - Debits: EXPENSE from account, TRANSFER out of account, LEND, REPAY_PAID.
- Credit card accounts show "Outstanding" (negative balance shown as amount due). Expense on card increases outstanding; transfer from bank to card reduces it.
- Person balance (positive = they owe me): LEND +, BORROW -, REPAY_RECEIVED -, REPAY_PAID +.
- Lending, borrowing, repayments and transfers are NOT counted in "spent" or "received" totals. They appear in their own cards ("Lent", "Borrowed").
- Totals for a period: Spent = sum of EXPENSE; Received = sum of INCOME; Net = Received - Spent.

### 4.3 Inbox state machine
`UNPARSED -> PARSING -> READY_TO_REVIEW -> CONFIRMED` or `DISCARDED`.
Failures: `PARSING -> UNPARSED` with errorCode (OFFLINE, TIMEOUT, QUOTA, INVALID_JSON, UNKNOWN) and attempts+1; retry via WorkManager. After 5 failed attempts mark FAILED, still keep text and offer manual filing. A user can always choose "File manually" which opens the manual form prefilled with the raw text as note.

### 4.4 CommandParser contract
```
interface CommandParser { suspend fun parse(input: ParseInput): ParseResult }
ParseInput(text, todayDate, accounts, categories, people)
ParseResult = Success(commands) | Failure(code, retryable)
```
- GeminiParser: Firebase AI Logic, model gemini flash class, JSON response schema enforced, temperature 0, timeout 20 s. System prompt: "Extract commands from Hinglish personal-finance text. Return only JSON. Use only given accounts/categories/people names; propose a new category only if none fits. Resolve relative dates from today. Amounts in rupees as numbers."
- RuleParser (fallback when AI fails): regex for amounts (k, lakh, comma numbers) and a few verbs; used only to pre-fill the manual form, never to auto-save.
- Validate JSON strictly; unknown fields ignored; invalid amounts or dates => Failure(INVALID_JSON).

### 4.5 Command types (JSON)
`{"commands":[ ... ]}` each with `type`, fields and `confidence` (0-1):
- expense {amount, account, category, date, note, items:[{name, amount}]}
- income {amount, account, category, date, note}
- transfer {amount, from_account, to_account, date}  (credit card bill payment = transfer bank -> credit card, never an expense)
- lend {person, amount, account, date}, borrow {person, amount, account, date}
- repayment_received {person, amount, account, date}, repayment_paid {person, amount, account, date}
- recurring {title, amount, account, category, frequency, day}
- buy_item {name, due: today|week|month|date, date?}
- todo {title, due_date?}
- reminder {title, date, time?, repeat}
- edit_last {field, new_value}
- unknown {text}
Examples:
- "200 ka grocery, 100 rice 60 chips 20 tomato 20 dhaniya" -> one expense 200, category Groceries, 4 items.
- "Kamlesh ko 20000 diye" -> lend. "Kamlesh ne 20k wapas kiye" -> repayment_received.
- "tiles shop ko 2 lakh diye" -> expense 200000, category Home/Construction, payee "tiles shop".
- "1 lakh credit card bill bhara" -> transfer from default bank to credit card.
- "rent 5500 auto debit hua" -> expense Rent plus a recurring rule monthly.
- "is mahine black pant lena hai" -> buy_item due month.
- "15 march ko Abhishek ki anniversary wish karna" -> reminder yearly, notify day before.

### 4.6 CommandExecutor
Takes confirmed (possibly edited) commands and runs them in ONE Room transaction. All-or-nothing. Resolves person by name/alias (creates Person if new, after confirmation), resolves account by name (default account if missing = last used). Writes records, marks InboxItem CONFIRMED, schedules reminder alarms, evaluates budgets, then shows toast "Saved 3 entries" with Undo (undo reverses the whole batch in one transaction for 10 s).
- Duplicate guard: if same amount + account + similar note exists within 2 minutes, show amber "Possible duplicate" badge on that command card (does not block).
- edit_last: targets the most recent confirmed Transaction; the review card shows a before/after diff.

### 4.7 Notifications
Channels: Reminders (high), Budget alerts (default), Inbox ready (low).
- Reminder: notify at the reminder time on the day (default 9:00 AM) and again 1 day before (default 9:00 AM). Tapping opens that reminder in an edit sheet. Notification actions: "Done" and "Snooze 1 day".
- Budget: notify once at 80% and once at 100% of a category's monthly limit.
- Inbox: "3 entries ready to review" when background retry succeeds. Tapping opens Review.
- Request POST_NOTIFICATIONS and SCHEDULE_EXACT_ALARM gracefully with an explanation screen; if denied, still save reminders and show an in-app warning banner.

---

## 5. Navigation and screens
Bottom navigation (5 tabs, icon + label, active tab has filled pill background): Home, Money, People, Plan, Settings. Top app bar is minimal: title left, contextual actions right. A floating "+" button (circle, primary color) appears on Home, Money, People and Plan.

### 5.1 Lock screen
Shown on cold start and when returning after 1 minute in background (configurable: immediately, 1 min, 5 min). Center: app mark, "xTrack is locked", button "Unlock". On open, BiometricPrompt appears automatically. Fail 3 times -> device PIN. Cancel -> stay on lock screen. Content is hidden in recents.

### 5.2 Home
Layout top to bottom:
1. Header: show "xTrack" and today's date from the phone clock (never a hardcoded date). Right side: Offline badge (only when offline) and an inbox-tray icon (not a mail envelope) with count badge.
2. Composer card: multi-line XTextarea with placeholder "Type or speak: 200 grocery, Kamlesh ko 20k diye..." Inside the card bottom row: mic icon button (left), character-free hint text, and a Send button (right, disabled when empty).
3. Quick-add chips under the composer: Expense, Income, Reminder, Buy, To-do. All chips have equal height (40dp) and 12dp horizontal padding, in a horizontally scrollable row so they never feel cramped. Tapping a chip opens the manual Add sheet on that type (works offline).
4. "Today" card: Spent today, Received today, accounts total.
5. "Due soon" list: ONLY reminders and to-dos due today or tomorrow (overdue items first, marked red "Overdue"), each with checkbox and a badge reading "Today" or "Tomorrow" (amber for today). Anything later lives in Plan, not here.
6. "Buy list" preview (top 3 for this week/month) with "View all".
7. Empty-state text for each section when empty.
8. LAYOUT SAFETY: every scrolling screen has at least 96dp bottom padding so the floating "+" button and the bottom navigation never cover the last item.

Click behavior:
- Mic: requests RECORD_AUDIO once. First tap starts listening: icon turns to a pulsing "stop" state, live partial text streams into the textarea, a thin waveform/pulse shows. Tap again stops. Text stays editable. It does NOT auto-send. If speech recognition is unavailable offline, show toast "Voice needs internet on this phone. Type instead." and focus the textarea.
- Send: saves InboxItem (instant), clears the box, shows toast "Saved. Understanding it...". If online, starts parsing and the Inbox badge shows a spinner; when done a Review sheet opens automatically. If offline, toast changes to "Saved offline. I'll understand it when internet is back." and the item shows in Inbox as "Waiting for internet".
- Inbox icon: opens Inbox screen (5.3).
- Due soon checkbox: marks done with strikethrough and an Undo toast.
- "+" button: opens Add sheet (5.4).

### 5.3 Inbox
List of InboxItems grouped by status: Ready to review, Waiting (offline/AI), Failed, Done (collapsed, last 20). Each row: raw text (2 lines), time, status badge.
- Tap "Ready to review" -> Review sheet.
- Tap "Waiting": bottom sheet with actions "Retry now", "File manually", "Delete".
- "Retry now" runs the parser immediately (needs internet); toast on result.
- Pull to refresh = retry all waiting.
- Swipe left = delete with Undo.
- Header action "Retry all".

### 5.4 Add (manual) sheet
Segmented tabs at top: Expense | Income | Transfer | Lend/Borrow | Buy | To-do | Reminder. Each is a form that works fully offline.
- Expense: Amount (large numeric input with ₹, supports "2k"/"1.5 lakh" typing), Account (XSelect), Category (XSelect with icons, plus "New category"), Date (defaults today, picker), Note, optional line items (Add item rows: name + amount; shows running total and mismatch warning).
- Income: amount, account, category, date, note.
- Transfer: amount, from, to, date.
- Lend/Borrow: segmented (I gave | I took | They repaid | I repaid), person (search + create), amount, account, date.
- Buy: name, due (Today | This week | This month | Pick date | No date).
- To-do: title, due date optional.
- Reminder: title, date, time, repeat (None | Monthly | Yearly), toggle "Also remind 1 day before" (on by default).
Footer: sticky primary "Save" button, secondary "Cancel". Validation messages appear inline under the field on Save press. Save closes the sheet, shows toast with Undo.

### 5.5 Review sheet (the core moment)
Full-height sheet titled "Review entries" with subtitle showing the original text in a muted quote box.
- One card per command: top row has type badge (Expense, Lend, Reminder...), confidence dot (amber outline if < 0.7), and a remove (x) button. Body shows editable fields in a compact grid. Tapping a field opens the right picker (account/category/person/date). Expense cards have an expandable "Items" section.
- Missing required field (e.g. no account) is highlighted in red with "Choose account".
- New category suggestion: inline info box "AI suggests new category 'Tiles'" with buttons "Create" and "Use Other".
- Possible duplicate badge when applicable.
- Footer (sticky): "Discard all" (ghost) and "Confirm N entries" (primary, disabled while any required field is missing).
- Confirm: saves in one transaction, closes, toast "Saved N entries" with Undo.
- Close sheet by dragging down: dialog "Keep for later?" -> item stays READY_TO_REVIEW in Inbox.

### 5.6 Money
- Top: range selector (Day | Week | Month | Year | Custom) with left/right arrows to move period.
- Summary: 2x2 cards: Spent, Received, Lent, Borrowed. Below: Net and a small trend sparkline.
- Chart card: toggle between "By category" (donut with legend) and "By day" (bars). Tapping a segment/bar filters the list.
- Tabs under the chart: Transactions | Categories | Accounts.
  - Transactions: grouped by date with day total on the right of each header. Row = category icon in muted circle, title (payee or note or category), caption (category, account), amount right-aligned (expense shown as -₹1,200, income as +₹5,000 in green). Search bar and Filter button (sheet with chips: type, category, account, person, amount range). Active filters show as dismissible badges.
  - Categories: each row shows spent this period, budget progress bar (green < 80%, amber 80-100%, red over) and a "Set budget" action opening a small sheet.
  - Accounts: each account card with balance (credit card shows "Outstanding"), tap opens that account's filtered transactions. "Add account" button.
- Tap a transaction: detail sheet with all fields, line items, linked person, buttons Edit, Duplicate, Delete (confirm dialog, then Undo toast).
- Export button in top bar -> Export sheet (see 5.9).

### 5.7 People
- Top card: "You are owed ₹X" and "You owe ₹Y".
- List: avatar initials, name, balance badge (green "owes you ₹20,000", red "you owe ₹5,000", muted "settled").
- Tap person: detail with balance header, timeline of ledger entries (date, type, amount, account), buttons "Add entry" and "Settle up". Settle up opens a sheet with the full amount prefilled (partial allowed), account selector and date; saves a repayment entry.
- "+" adds a person manually.

### 5.8 Plan
Tabs: Buy | To-do | Reminders. Each shows grouped sections: Today, This week, This month, Later, Done (collapsed).
- Row: checkbox, title, due badge. Tap checkbox -> done (strikethrough, moves to Done, Undo toast). Tap row -> edit sheet. Swipe left -> delete with Undo.
- Reminders rows also show the repeat badge (Yearly/Monthly) and next date.
- Empty state per tab with a primary "Add" button.

### 5.9 Settings
Sections as cards:
- Appearance: Theme (System | Light | Dark).
- Security: App lock toggle, lock timeout.
- AI: status line ("Ready" or "Waiting: quota reached, will retry"), number of waiting entries, "Retry now" button.
- Accounts, Categories, Budgets: manage lists (add, rename, archive; default categories can be renamed but not deleted if used).
- Notifications: reminder time, day-before toggle, budget alerts toggle, permission status with "Fix" button.
- Backup and export:
  - Export Excel (.xlsx): choose range (This month, Last month, This year, All, Custom), then Generate (progress), then Android share sheet. Sheets: Expenses (one row per item when items exist), Income, Transfers, Ledger, People balances, Buy list, To-do, Reminders, Monthly summary (totals per category per month). Header row bold, amounts as numbers with Indian number format, dates as real dates.
  - Export/Import JSON backup. Import asks "Merge" or "Replace all" with a confirm dialog.
  - Auto backup: Android Auto Backup enabled for the database; show "Last backup" info if available.
- About: version, "Data stays on this phone".

---

## 6. Key flows
1. Capture (online): type/speak -> Send -> InboxItem saved -> parse (spinner on Inbox badge) -> Review sheet opens -> edit if needed -> Confirm -> records saved -> toast with Undo.
2. Capture (offline): Send -> saved, status Waiting for internet -> I keep working manually -> internet returns -> WorkManager parses -> notification "N entries ready to review" -> tap -> Review.
3. AI quota exceeded: parser returns QUOTA -> item stays Waiting with "AI limit reached, will retry" -> retry later with longer backoff -> I can file manually any time.
4. Manual entry: "+" -> Add sheet -> form -> Save -> toast.
5. Correction: say or type "last wala 250 kar do" -> edit_last card with diff -> Confirm. Or tap transaction -> Edit.
6. Lend then repay: "Kamlesh ko 20k diye" -> person balance +20,000 (owes me) and account debit; later "Kamlesh ne 20k diye" -> balance 0 and account credit. Neither touches Spent/Received.
7. Credit card: spend on card -> outstanding up; "1 lakh credit card bill bhara" -> transfer bank to card -> outstanding down, Spent unchanged.
8. Recurring: rule's due date arrives -> app auto-creates the transaction as a draft in Inbox "Rent 5,500 due today - Confirm" (never silently).
9. Budget: confirming an expense that crosses 80%/100% triggers one notification and updates the progress bar.
10. Reminder: alarm fires on the day and 1 day before; notification actions Done / Snooze.
11. Export: Settings or Money -> Export -> range -> .xlsx -> share sheet.

---

## 7. Edge cases and states
- Every list has an empty state, a loading skeleton and an error state with Retry.
- Parsing returns zero commands -> Review shows "I couldn't find anything to save" with buttons "File manually" and "Edit text and retry".
- Ambiguous person (two Kameshes) -> picker in the card.
- Negative or zero amounts rejected. Future-dated expenses allowed with a "Future" badge.
- Deleting an account or category in use is blocked; offer archive or reassign.
- Device time zone or date change recalculates "Today/Week/Month" groups.
- Rotation and process death keep unsaved form state.
- Large datasets: paginate transactions (Paging 3), compute summaries in SQL.

## 8. Accessibility and polish
48dp targets, TalkBack labels on all icons, contrast AA in both themes, dynamic font size support, haptic feedback on confirm and delete, consistent 150-200 ms motion.

## 9. Not in v1
Bank SMS reading, receipt photos, home-screen widget, multi-user, cloud sync.

## 10. Build order (do this in stages and make each stage run before moving on)
1. Design system components, theme (light/dark), navigation shell, lock screen.
2. Room entities, DAOs, repositories, manual Add sheet for all types, Money list.
3. Inbox, composer, voice input, CommandParser (Gemini via Firebase AI Logic), Review sheet, CommandExecutor with Undo.
4. People ledger, accounts and credit card logic, budgets.
5. Plan (buy, to-do, reminders), notifications, recurring rules.
6. Offline retry (WorkManager), Excel and JSON export/import, backup, polish.
