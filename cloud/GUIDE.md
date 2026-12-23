> **Not used for now:** you chose the tunnel instead (see `TUNNEL_GUIDE.md`). This guide is kept in case you
> move to an online server later. Aiven no longer has a free MySQL plan.

# Put RDV USTO online (free): Render + Aiven

When you finish, you have:

- a **fixed address** like `https://rdv-usto.onrender.com`, the same forever;
- the app **installed on your phone** (an icon on the home screen, opens full screen);
- it works **when your Mac is off**, from anywhere (Wi-Fi or mobile data);
- the **desktop app and the phone share the same data**.

It takes about 45 minutes, once. You need 3 free accounts: **Aiven** (the database), **GitHub** (stores
your code), **Render** (runs the phone server). Create them yourself; never send your passwords to anyone.

> Free plans change. If a screen looks different from this guide, look for the same words.

---

## Part 1 — The online database (Aiven)

1. Go to **aiven.io** → **Sign up** (you can sign up with Google or GitHub).
2. Click **Create service** → choose **MySQL**.
3. Choose the **Free plan**. For the region, pick one in **Europe** (for example Frankfurt) if offered.
4. Name it `rdv-usto` → **Create service**.
5. Wait until the status says **Running** (2–5 minutes).
6. On the service's **Overview** page, find **Service URI**. Click the **copy** button next to it.
   It looks like `mysql://avnadmin:XXXXXXXX@mysql-rdv-usto-xxx.aivencloud.com:12345/defaultdb?ssl-mode=REQUIRED`.
   It contains the password: don't share it or post it anywhere.

## Part 2 — Copy your data into it

On the Mac, open **Terminal**, then:

```bash
cd ~/NetBeansProjects/rdv-usto
```

```bash
bash cloud/copy-to-aiven.sh
```

When it asks, paste the **Service URI** and press Enter (nothing appears while you paste: that's normal).

You should see each table with its number of rows, then:

```
Done. For Render and for db.properties, the database address is:
  jdbc:mysql://mysql-rdv-usto-xxx.aivencloud.com:12345/defaultdb?sslMode=REQUIRED&serverTimezone=Africa/Algiers&characterEncoding=UTF-8
  user: avnadmin
```

**Copy that `jdbc:mysql://...` line into a note**: you need it in Parts 4 and 6.

- Your database on the Mac is only read, never changed.
- If it says the online database "already has the app's tables", the copy was already done: go on.

## Part 3 — Put the code on GitHub

1. Go to **github.com** → **Sign up** (if you don't have an account).
2. Click **+** (top right) → **New repository**. Name: `rdv-usto`. Choose **Private**. Don't tick anything else.
   → **Create repository**.
3. In Terminal (still in the project folder), run these one by one. Replace `YOUR-NAME` with your GitHub username:

```bash
git init
```

```bash
git add .
```

```bash
git commit -m "RDV USTO"
```

```bash
git branch -M main
```

```bash
git remote add origin https://github.com/YOUR-NAME/rdv-usto.git
```

```bash
git push -u origin main
```

When `git push` asks for a password, GitHub wants a **token**, not your password:
GitHub → your photo → **Settings** → **Developer settings** → **Personal access tokens** → **Tokens (classic)**
→ **Generate new token** → tick **repo** → **Generate** → copy it and paste it as the password.

**Safe by design:** the file `.gitignore` keeps your database password (`db.properties`), the demo
accounts list and the built files off GitHub.

## Part 4 — Run it online (Render)

1. Go to **render.com** → **Get started** → **sign up with GitHub** (easiest).
2. Click **New +** → **Web Service** → choose your `rdv-usto` repository (click **Configure account** if it's not listed).
3. Fill in:
   - **Name**: `rdv-usto` (this becomes your address: `rdv-usto.onrender.com`, or with a few extra letters if taken)
   - **Region**: **Frankfurt** (close to Aiven in Europe = faster)
   - **Language / Runtime**: **Docker** (Render finds the `Dockerfile` by itself)
   - **Instance type**: **Free**
4. Under **Environment Variables**, add these 3 (Name → Value):

   | Name | Value |
   |---|---|
   | `RDV_DB_URL` | the `jdbc:mysql://...` line from Part 2 |
   | `RDV_DB_USER` | `avnadmin` |
   | `RDV_DB_PASSWORD` | the password from Aiven (the part between `avnadmin:` and `@` in the Service URI, or "Password" on Aiven's page) |

5. Click **Deploy Web Service**. The first build takes **5–10 minutes**. Wait for **Live** (green).
6. Your address is at the top, like `https://rdv-usto.onrender.com`. Open it: you should see the RDV USTO login page.

## Part 5 — ⚠️ Change the demo passwords

Now the site is **on the internet**: anyone who knows a demo password could sign in.
Before you share the address, open the desktop app, sign in as admin and **give every demo account
a new password** (especially the **admin** and **support** accounts). Use passwords nobody can guess.

## Part 6 — Make the desktop app use the online data

So the Mac and the phone show the same appointments:

1. Find the file `db.properties`:
   - running from **NetBeans**: in the project folder `rdv-usto`;
   - the **installed app**: in your home folder, `.rdv-usto/db.properties` (Finder → Go → Go to Folder → `~/.rdv-usto`).
2. **Make a copy of it first** (for example `db.properties.local`), so you can go back.
3. Open it with TextEdit and change it to:

```
url=jdbc:mysql://...the line from Part 2...
user=avnadmin
password=the Aiven password
phone.url=https://rdv-usto.onrender.com
```

4. Restart the desktop app. Click **Sur mon téléphone** (bottom of the window): it now shows your
   **online address** and its QR code.

> The desktop app may feel a little slower than before: every click now asks a database on the internet.

## Part 7 — Install it on your phone

- **iPhone**: open the address in **Safari** → tap **Share** (square with an arrow) → **Add to Home Screen** → **Add**.
- **Android**: open it in **Chrome** → menu **⋮** → **Install app** (or **Add to Home screen**).

The RDV USTO icon appears. Open it from there: full screen, like a real app.

## Part 8 — Keep it awake (optional)

The free Render server falls asleep after **15 minutes** without visitors; the next visit waits 30–60
seconds. To keep it awake, a free "pinger" can visit it every 10 minutes:

1. Go to **uptimerobot.com** → sign up (free).
2. **Add New Monitor** → type **HTTP(s)** → URL: your address → interval **5–10 minutes** → **Create**.

(Check that Render's current rules allow it; the free plan's monthly hours are enough for one app all month.)

---

## Updating the online app later

After you change the code on the Mac, send it to GitHub:

```bash
git add .
```

```bash
git commit -m "Update"
```

```bash
git push
```

Render sees it and rebuilds by itself (5–10 minutes).

## If something goes wrong

| What you see | What to do |
|---|---|
| Render build failed | Render → your service → **Logs**: copy the red lines and send them to me. |
| Page loads but sign-in says the server is unavailable | Check the 3 variables in Render → **Environment** (no spaces before/after). Is Aiven **Running**? |
| First opening takes a minute | Normal on the free plan (the server was asleep). See Part 8. |
| Times or "today" look wrong | They use Algeria's time; tell me what you see. |
| Want to go back to the local database | Put back your copy `db.properties.local` as `db.properties`. |
