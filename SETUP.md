# Set up Twogether for the two of you

You'll create your own free Firebase project, put your two email addresses in it,
and build the app once. Your photos never touch anyone else's project.

Only **one** of you needs to do steps 1–8. The other person just installs the app.

**You need**
- Two Android phones (Android 8 or newer) with the Google Play Store. There is no iPhone version.
- A Google account each.
- A computer with the latest [Android Studio](https://developer.android.com/studio).

Everything is free. Stay on Firebase's **Spark** plan and never click **Upgrade**.

> Menus in the Firebase console move around sometimes. If you can't find
> something, type its name in the console's search box.

---

## 1. Get the code

1. On this GitHub page, click **Code → Download ZIP**, then unzip it.
2. In Android Studio: **File → Open…** and choose the unzipped folder (the one that
   contains `settings.gradle.kts`). Click **Trust Project**.
3. Wait for the progress bar at the bottom to finish. The first time downloads a lot.
   If it offers to install something, accept. If it offers to upgrade AGP, ignore it.

Below, "the project folder" means this folder.

## 2. Create your signing key

This key proves that updates to the app come from you.

1. **Build → Generate Signed App Bundle or APK… → APK → Next**.
2. Under *Key store path*, click **Create new…** and fill in:
   - **Key store path:** the project folder, file name `twogether-release.jks`
   - **Password** (both places): the same password. Use only letters and numbers.
   - **Alias:** `twogether`
   - **First and last name:** anything
3. Click **OK**, then **Cancel** the first window. You only needed the key file.
4. In the project folder, create a text file called `keystore.properties` with these
   four lines, using your own password:

   ```properties
   storeFile=twogether-release.jks
   storePassword=YOUR_PASSWORD
   keyAlias=twogether
   keyPassword=YOUR_PASSWORD
   ```

   On Windows, make sure it isn't saved as `keystore.properties.txt`.

**Back up both files somewhere private.** Without them you can't update the app later
without uninstalling it, which deletes your saved photos.

**Now get the key's fingerprint:**

1. In Android Studio, press **Ctrl** twice, type `gradle signingReport`, and press **Enter**.
2. In the output, find the part that says **Variant: release**.
3. Copy its **SHA1** line (it looks like `AB:CD:12:…`). You need it in the next step.

## 3. Create your Firebase project

1. Go to [console.firebase.google.com](https://console.firebase.google.com) and create a
   project with any name. Turn **off** Google Analytics.
2. **Turn on Google sign-in:** open **Security → Authentication → Get started → Sign-in method
   → Google**, switch on **Enable**, choose a support email, and click **Save**.
3. **Add the app:** on the project's home page, click the **Android** icon. Enter the package
   name exactly as `app.twogether` and click **Register app**. Skip the remaining steps there.
4. **Add the fingerprint:** open **Settings → General**, scroll to **Your apps**, click
   **Add fingerprint**, paste the SHA1 from step 2, and save.
5. **Download the config last:** in the same place, click **google-services.json** to download
   it. Put it in the project's **`app`** folder. The name must be exactly `google-services.json`
   (not `google-services (1).json`).

## 4. Create the database

1. Open **Databases & Storage → Firestore → Create database**.
2. Choose a location near you. You can't change it later.
3. If it asks for an edition, choose **Standard**. If it asks for a database ID, leave it as
   `(default)`.
4. Choose **Production mode** and click **Create**.

## 5. Put in your two emails

These rules are what keep everyone else out.

1. Open `firestore.rules` from the project folder in any text editor.
2. Near the top, replace the two example addresses with your two Google account emails, **in
   lowercase**. Keep the quotes, and the comma after the first one:

   ```
   'first.person@example.com',   // ← you
   'second.person@example.com'   // ← your partner
   ```

3. Copy the **whole file**. In Firebase, open **Firestore → Rules**, replace everything there
   with it, and click **Publish**.

## 6. Make the widget update instantly (optional)

Without this step, new photos reach the widget in about 15 minutes instead of seconds.

> ⚠ **Don't use "Generate new private key" in the Firebase console.** That gives you an admin
> key to your whole project, and this key gets built into the app. Follow these steps instead.

1. Go to [console.cloud.google.com](https://console.cloud.google.com) and choose your project
   at the top.
2. Open **IAM & Admin → Service Accounts → Create service account**.
3. Name it `twogether-push` and click **Create and continue**.
4. For the role, choose **Firebase Cloud Messaging API Admin**, and nothing else. Click
   **Continue → Done**.
5. Click the new account → **Keys → Add key → Create new key → JSON → Create**.
6. Rename the downloaded file to `fcm-sender.json` and put it in the project folder.
7. **Check it:** open the file. The `client_email` line must start with `twogether-push@`. If it
   starts with `firebase-adminsdk`, it's the wrong key.

## 7. Build the app

1. In Android Studio: **File → Sync Project with Gradle Files**.
2. **Build → Select Build Variant…** and set **:app** to **release**.
3. **Build → Generate App Bundles or APKs → Generate APKs**.
4. Your app is at `app/build/outputs/apk/release/app-release.apk`.

## 8. Send it to both phones

1. In Firebase, search for **App Distribution** and click **Get started**.
2. Drag in `app-release.apk`, add both your emails as testers, and click **Distribute**.
3. On each phone, open the invitation email and follow it. Allow **Install unknown apps** if
   Android asks. Play Protect may warn you because the app isn't from the Play Store.

**Never post your APK publicly.** It contains your push key.

---

## 9. Pair your phones

Do this together, or on a call.

1. Both of you open Twogether and tap **Continue with Google**, using the two emails from step 5.
2. One person taps **Show my code**. The other types in the 6 digits within 10 minutes and taps
   **Pair**.
3. **Don't skip this one.** Read the 40-digit safety code to each other, in person or on a call. If
   it's exactly the same, both tap **They match**. If even one digit differs, tap **They don't
   match**.
4. Add the widget: hold an empty spot on your home screen → **Widgets → Twogether**.

If the widget only updates after opening the app, go to the phone's settings for Twogether,
turn on **Auto launch** (if your phone has it), and allow background activity.

## Using it

- **Send a photo:** take one or pick one, up to 8 a day each. The widget shows your partner's latest.
- **Memories:** earlier days are kept on both phones.
- **Moods:** put your dot on the pad and add a note. You see both dots.
- **Unpair** (⋮ menu) deletes everything, on both phones and in Firebase. There's no undo. The
  other phone clears itself the next time Twogether is opened on it.

## Keep it private

- **One Firebase project per couple.** Put only your two emails in the rules, and don't add anyone
  else as a member of your Firebase project.
- **Turn on 2-Step Verification** for both Google accounts.
- **Use a screen lock** on both phones. Anyone holding an unlocked phone can open the app, and the
  widget shows the latest photo on your home screen.
- In Firebase Authentication, leave **Google** as the only sign-in method.

---

## Change the time zone

The app's day starts at midnight in **India**, and times are shown in Indian time. It works
anywhere, but if you live elsewhere you'll probably want to change it. Do this before step 5 and
step 7, or redo them afterwards.

| Where you are | `AppConfig.kt` | `firestore.rules` |
|---|---|---|
| India (default) | `"Asia/Kolkata"` | `330` |
| UK | `"UTC+00:00"` | `0` |
| Central Europe | `"UTC+01:00"` | `60` |
| US East | `"UTC-05:00"` | `-300` |
| US West | `"UTC-08:00"` | `-480` |
| Singapore | `"UTC+08:00"` | `480` |

1. In `app/src/main/java/app/twogether/AppConfig.kt`, change `DAY_TIME_ZONE`.
2. In `firestore.rules`, find `duration.value(330, 'm')` and change `330` to the number of
   minutes ahead of UTC (negative if behind).

The two must match, or photos won't send for part of the day. With daylight saving, times in
the app are one hour behind in summer. That's harmless.

## If something goes wrong

| Problem | Fix |
|---|---|
| `File google-services.json is missing` | Put it in the `app` folder, with exactly that name (step 3). |
| `Unresolved reference 'default_web_client_id'` | Google sign-in was off when you downloaded the file. Turn it on, then download the file again (step 3). |
| Google sign-in fails in the app | The fingerprint is missing or belongs to another variant. Use the SHA1 under **Variant: release** (step 2), add it in Firebase, and wait 10 minutes. |
| "Firebase said no" | The emails in the published rules don't match the account you signed in with, or the rules weren't published (step 5). |
| Photos are refused | Check that the phone's date and time are automatic, and that the time zones match. |
| The phone won't install an update | Raise `versionCode` by 1 in `app/build.gradle.kts` and build with the same signing key. |
| The built file is called `app-release-unsigned.apk` | `keystore.properties` is missing or misnamed (step 2). |

## Never share these files

`google-services.json`, `fcm-sender.json`, `keystore.properties`, `twogether-release.jks` and your
APK. Git ignores them all, but **GitHub's "upload files" page does not**, so never drag this folder
onto it. If you publish your own copy of the code, take your emails out of `firestore.rules` first.
