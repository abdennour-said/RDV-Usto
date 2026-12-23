# Your Mac as the server, with a fixed address (Tailscale tunnel, free)

When you finish, you have:

- a **fixed https address** like `https://mon-mac.tail1234.ts.net`, the same forever;
- the app **installed on your phone** (an icon on the home screen, full screen);
- it works **from anywhere** (Wi-Fi or mobile data), **as long as the Mac is on and awake**;
- the phone and the desktop app use **the same database** (the one on your Mac): nothing to move.

About 20 minutes, once. You need one free **Tailscale** account (sign in with Google, Apple, Microsoft or GitHub).

---

## Part 1 — Install the new version of the app

1. Open the file `dist/RDV USTO-1.0.dmg` (in the project folder).
2. Drag **RDV USTO** into **Applications** → **Replace**.

## Part 2 — Start Tailscale (once)

Open **Terminal** and run these one by one.

Start Tailscale, now and at every start of the Mac (it asks for your Mac password — that's normal):

```bash
sudo brew services start tailscale
```

Sign in (a link opens in the browser: sign in with Google, Apple, Microsoft or GitHub):

```bash
tailscale up
```

## Part 3 — Start the phone server in the background

From the project folder:

```bash
cd ~/NetBeansProjects/rdv-usto
```

```bash
bash cloud/phone-server.sh on
```

It should say **"The phone server is running"**. From now on it starts by itself when you log in to the
Mac, even if the desktop app is closed.

## Part 4 — Open the tunnel (your fixed address)

```bash
tailscale funnel --bg 8765
```

- The **first time**, it prints a **link** to turn on Funnel / HTTPS for your account. Open it, click
  **Enable** (or **Approve**), then run the same command again.
- Then it prints your address, like: `https://mon-mac.tail1234.ts.net` → **copy it**.
- `--bg` means it stays on in the background, also after restarting the Mac.

Test: open that address in Safari on the Mac → you should see the RDV USTO login page.

## Part 5 — Tell the app its address

So the **Sur mon téléphone** button shows the fixed address and its QR code:

1. Finder → **Go** → **Go to Folder** → type `~/.rdv-usto` → open `db.properties` with **TextEdit**.
2. Add this line at the end (with **your** address), then save:

```
phone.url=https://mon-mac.tail1234.ts.net
```

3. If you also run the app from **NetBeans**, add the same line to `db.properties` in the project folder.
4. Restart the phone server so it reads it:

```bash
bash cloud/phone-server.sh on
```

5. Open the desktop app → click **Sur mon téléphone** (bottom of the window): you see the fixed address and a QR code.

## Part 6 — ⚠️ Change the demo passwords

The address is now **on the internet**: anyone who knows a demo password could sign in.
Before you share it, sign in to the desktop app as admin and give **every demo account a new password**
(especially **admin** and **support**). Use passwords nobody can guess.

## Part 7 — Install it on your phone

1. Turn **Wi-Fi off** on the phone (to be sure it works from anywhere), then scan the QR code
   (or type the address in Safari).
2. **iPhone**: Safari → **Share** (square with an arrow) → **Add to Home Screen** → **Add**.
   **Android**: Chrome → **⋮** → **Install app**.

The RDV USTO icon appears on the home screen.

## Part 8 — Keep the Mac awake

The Mac is the server: if it **sleeps**, the phone can't reach it.

- **System Settings** → **Battery** → **Options…** → turn on
  **"Prevent automatic sleeping on power adapter when the display is off"**, and keep the Mac **plugged in**.
- Closing the lid puts a MacBook to sleep (unless an external screen is connected): leave it open.

---

## Everyday

| You want to… | Do this |
|---|---|
| Check that it works | `bash cloud/phone-server.sh status` |
| Stop the phone version | `bash cloud/phone-server.sh off` then `tailscale funnel reset` |
| Start it again | `bash cloud/phone-server.sh on` then `tailscale funnel --bg 8765` |
| See your address again | `tailscale funnel status` |
| After installing a new version of the app | `bash cloud/phone-server.sh on` (restarts the server) |

## If something goes wrong

| What you see | What to do |
|---|---|
| The phone can't open the address | Is the Mac on, awake, and online? Run `bash cloud/phone-server.sh status` and `tailscale funnel status`. |
| "failed to connect to local Tailscale service" | Run `sudo brew services start tailscale` again. |
| The server is NOT running | The status command shows the last lines of the log: send them to me. |
| The login page opens, but sign-in says the server is unavailable | MySQL isn't running on the Mac: start it (System Settings → MySQL). |
