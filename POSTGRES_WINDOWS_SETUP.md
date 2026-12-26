# PostgreSQL setup on Windows (before the first IntelliJ run)

Do these steps once. After this, the **BizPOS Application** run configuration in IntelliJ starts the app.

The commands below use PostgreSQL 17. If you install another version (16, 18, ...), change `17` in the path.

---

## 1. Install PostgreSQL

1. Download the Windows installer from <https://www.postgresql.org/download/windows/> (the EDB installer).
2. Run it and keep these values:
   - **Port:** `5432`
   - **User:** `postgres`
   - **Password:** choose a password and remember it. You need it in step 5.
3. Keep the **Command Line Tools** component selected. It installs `psql`.

The program files go to `C:\Program Files\PostgreSQL\17\`. `psql` is in the `bin` folder. It is usually not on `PATH`, so the commands below use the full path.

---

## 2. Open a terminal in the project folder

In IntelliJ: **View > Tool Windows > Terminal**. It opens in the project folder (the folder with `pom.xml`).

Use **PowerShell** or **Git Bash**. Pick one column below and use it for all commands.

---

## 3. Create the database

**PowerShell** (or CMD):

```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -U postgres -c "CREATE DATABASE bizpos;"
```

**Git Bash**:

```bash
"/c/Program Files/PostgreSQL/17/bin/psql.exe" -U postgres -c "CREATE DATABASE bizpos;"
```

`psql` asks for the `postgres` password. Type the password from step 1. The screen shows no stars while you type; this is normal.

Expected result: `CREATE DATABASE`.

---

## 4. Create the tables and the default Admin

**PowerShell**:

```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -U postgres -d bizpos -f schema.sql
```

**Git Bash**:

```bash
"/c/Program Files/PostgreSQL/17/bin/psql.exe" -U postgres -d bizpos -f schema.sql
```

Expected result: `CREATE TABLE`, `CREATE FUNCTION`, `CREATE TRIGGER`, `INSERT 0 1`, `COMMIT` lines, with no `ERROR`.

> `schema.sql` drops and recreates all tables. Run this command **once**. If you run it again later, all data is deleted.

### Check that it worked

**PowerShell**:

```powershell
& "C:\Program Files\PostgreSQL\17\bin\psql.exe" -U postgres -d bizpos -c "SELECT email, role, status FROM users;"
```

**Git Bash**:

```bash
"/c/Program Files/PostgreSQL/17/bin/psql.exe" -U postgres -d bizpos -c "SELECT email, role, status FROM users;"
```

Expected: one row with `admin@example.com`, `Admin`, `ACTIVE`.

---

## 5. Create the `.env` file

In the project folder, make a copy of `.env.example` named `.env`. Edit it like this:

```properties
DATABASE_URL=jdbc:postgresql://localhost:5432/bizpos
PGUSER=postgres
PGPASSWORD=your_postgres_password
DB_SSL=false
JWT_SECRET=change-this-to-a-long-random-string-of-at-least-32-chars
PORT=8080
APP_TIMEZONE=UTC
CURRENCY=GHS
BUSINESS_NAME=BizPOS Store
```

Rules:

- Replace `your_postgres_password` with the password from step 1.
- No spaces around `=`. No quotes around values.
- If the password contains `\`, write it two times (`\\`).
- `JWT_SECRET` can be any random text with 32 or more characters. A long sentence with no spaces is fine.
- Keep `DB_SSL=false` for a local database.

---

## 6. Start the app in IntelliJ

1. Press **Run** and choose **BizPOS Application**.
2. Wait until the console shows `Started BizPosApplication`.
3. Open <http://127.0.0.1:8080>.
4. Sign in with `admin@example.com` and `Admin@12345`.
5. Change the password right away (the **Password** button in the top bar).

To check the database connection, open <http://127.0.0.1:8080/api/health>. It must show `"status":"ok"` and `"database":"up"`.

---

## Common problems

| Message or symptom | Cause and fix |
|---|---|
| `The term 'psql' is not recognized` | Use the full path `& "C:\Program Files\PostgreSQL\17\bin\psql.exe"`, as shown above. |
| `password authentication failed for user "postgres"` | Wrong password. Use the password you set during install. `PGPASSWORD` in `.env` must be the same password. |
| `could not connect to server: Connection refused` or `/api/health` shows `"database":"down"` | The PostgreSQL service is not running. Press `Win+R`, type `services.msc`, find `postgresql-x64-17` and click **Start**. Check that the port is `5432`. |
| The installer says port `5432` is in use | You already have PostgreSQL. Use that one, or install on another port and use the new port in `.env` and in `DATABASE_URL`. |
| `database "bizpos" already exists` | The database is there. Skip step 3 and run only the command in step 4. |
| App starts, but login shows a database error | `.env` is missing or has a wrong value, or you did not run step 4. Check the console output and open `/api/health`. |
| `FATAL: password authentication failed` in the IntelliJ console | Fix `PGPASSWORD` in `.env` and start the app again. |
