# VIP Connect SDK Integration for Android

This repository contains a sample application that demonstrates integration and use of the VIP Connect SDK for Android.

More instructions about the VIP Connect SDK can be found in our [main documentation](https://developer.vippreferred.com/).

## Integration Requirements

To interact with the VIP Connect services, first setup an [operator](https://developer.vippreferred.com/Onboarding/operator-setup) with Pavilion Payments.
This will allow you to create an [authentication token](https://developer.vippreferred.com/Onboarding/generate-jwt) for use with the Pavilion APIs
to [create a patron session](https://developer.vippreferred.com/Resources/API%20Library/patron-session-existing) for your customer. 

After getting a session id, [launch the VIP SDK web component via URL](https://developer.vippreferred.com/Guides/invoke-web-component) inside
an [Auth Tab](https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab) (shown in `MainActivity.kt`). An Auth Tab is a browser tab made for
sign-in style flows: your app starts it with a url and a redirect scheme, and the browser hands the result back to your app. It is the Android
counterpart of `ASWebAuthenticationSession` on iOS.

The sample runs the Auth Tab in private (incognito) mode by calling `setEphemeralBrowsingEnabled(true)` when the patron's browser supports
[ephemeral browsing](https://developer.chrome.com/docs/android/custom-tabs/guide-ephemeral-tab). The tab then shares no cookies or website data with
the browser or with earlier sessions. Browsers that do not support it open a normal tab.

This demo app uses Composable functions to create its UI, but Compose is not a requirement to use the VIP SDK; you may launch an Auth Tab through any
method appropriate for your app.

VIP Connect uses [Finicity Connect WebSDK](https://developer.mastercard.com/open-finance-us/documentation/connect/integrating/sdk/web-sdk/sdk/) or [Plaid Hosted Link](https://plaid.com/docs/link/hosted-link/) to securely connect your customer's bank accounts with VIP Connect; launching
the VIP Connect SDK inside an Auth Tab (in private mode, as described above) is necessary to provide the best experience to your customers.

### WebViews are not supported

Do not host VIP Connect in an embedded WebView (`android.webkit.WebView`). It is not supported for native Android apps. When a patron adds a bank account, they sign
in at their bank through OAuth, and that sign-in must not run inside an embedded WebView:

- **Finicity (Mastercard Data Connect):** Mastercard's [integration guide](https://developer.mastercard.com/open-finance-us/documentation/connect/integrating/non-sdk/non-sdk-android/) says the bank's OAuth session must open in a secure container
  "as we don't support WebViews for OAuth process".
- **Plaid:** Plaid's [WebView page](https://plaid.com/docs/link/webview/) says "Using webviews to present Link is deprecated", and its
  [changelog](https://plaid.com/docs/changelog/) says WebView-based integrations are no longer allowed for new Plaid customers (April 2025).
- **Banks restrict it.** Both providers name Chase as a bank that restricts sign-in from WebViews.

An Auth Tab, and the Custom Tab it falls back to, run in the patron's browser, not in an embedded WebView, so bank sign-in works in them.

## Returning to the app from VIP Connect

Upon completion or cancellation, VIP Connect will navigate to the address at the `returnURL` param passed during [session creation](https://developer.vippreferred.com/Resources/API%20Library/patron-session-existing).
The sample app uses `closevip://done` as an example `returnURL`, which your app may use or modify as needed.

The scheme of the `returnURL` (`closevip`) is passed to the Auth Tab as its redirect scheme. When VIP Connect navigates to the `returnURL`, the Auth Tab
closes and your app receives the result in the `ActivityResultCallback` registered with `AuthTabIntent.registerActivityResultLauncher`:

| Result code | Meaning |
|---|---|
| `AuthTabIntent.RESULT_OK` | VIP Connect navigated to the `returnURL`; the session has ended. `resultUri` holds the full url |
| `AuthTabIntent.RESULT_CANCELED` | The patron closed the tab. The transaction may still have completed if they closed it at the end |

If the patron's browser does not support Auth Tab, the same call opens a Custom Tab instead. The `returnURL` then comes back to the app through
the intent filter for the `closevip` scheme in `AndroidManifest.xml`, which `MainActivity` handles in `onNewIntent`. The scheme in the manifest must
match the scheme of your `returnURL`.

The scheme of the `returnURL` must be the same in all three of these places. If one differs, the tab will not close by itself.

| Place | In the sample |
|---|---|
| The `returnURL` field of the create-session request | `RETURN_URL` in `VIPSessionUrlViewModel.kt` |
| The redirect scheme given to the Auth Tab | `RETURN_SCHEME`, passed to `AuthTabIntent.launch(...)` in `MainActivity.kt` |
| The intent filter in `AndroidManifest.xml` | `<data android:scheme="closevip" />`, on an activity declared `singleTask` |

Closing on the `returnURL` needs no App Link. The bank-return link below does.

## Returning from the patron's bank app

Pavilion connects bank accounts through one of two providers, Finicity or Plaid. Your operator is configured for one of them, and your app
does not need to know which. Each provider has its own parameter for the link that returns the patron from their bank's app:

| Your operator uses | Parameter |
|---|---|
| Finicity | `finicityRedirectUrl` |
| Plaid | `plaidRedirectUrl` |

Pass the same App Link in both. VIP Connect uses the one that matches your operator and ignores the other, so the same build works
whichever provider your operator is on, and keeps working if that changes.

When a patron adds a bank account, the bank signs them in. Where that happens depends on the patron's phone, not on your app:

| Patron's situation | What happens | What your app needs |
|---|---|---|
| The bank signs in on a web page (the bank has no app, or its app is not installed) | Sign-in happens inside the same browser tab. The patron never leaves your app | Nothing more. The sample works as it is |
| The bank's app is installed and the bank uses it for sign-in | Android switches to the bank's app. After the patron approves, something has to bring them back to your app | A verified App Link that your app claims, passed to VIP Connect in both parameters |

Without the link, the patron is left in the bank's app after approving and has to switch back to your app by hand. With the link, the bank's
app returns them to your app automatically.

You cannot choose to support only the first case: any patron whose bank has its own app can be in the second.

### Configure your app

The sample includes the link, but it has to be on a domain you control, verified for your app. Set the host and path in `local.properties`
(see [Steps](#steps)); the sample has placeholders:

| Setting | Example | What it is |
|---|---|---|
| `vip.bankReturnHost` and `vip.bankReturnPath` | `www.yourdomain.com` and `/vip-connect/bank-return` | Your bank-return link, `https://www.yourdomain.com/vip-connect/bank-return`. The page does not need to exist |
| `applicationId` in `app/build.gradle.kts` | `com.yourcompany.yourapp` | Your app's package name |

The build uses them for:

- **`finicityRedirectUrl` and `plaidRedirectUrl`**, added to the VIP Connect url in `VIPSessionUrlViewModel.kt` (`createVIPSessionUrl`).
- **The App Link intent filter** (`android:autoVerify="true"`) on `BankReturnActivity` in `AndroidManifest.xml`.

Then register the link:

1. **List your app in your domain's Digital Asset Links file.** Serve `https://<vip.bankReturnHost>/.well-known/assetlinks.json` over https,
   with no redirects, as JSON. The fingerprint is the SHA-256 of the certificate that signs your app (`./gradlew signingReport` shows it for
   your debug and release keys):

   ```json
   [
     {
       "relation": ["delegate_permission/common.handle_all_urls"],
       "target": {
         "namespace": "android_app",
         "package_name": "com.yourcompany.yourapp",
         "sha256_cert_fingerprints": ["AB:CD:..."]
       }
     }
   ]
   ```

   See Android's [Verify App Links](https://developer.android.com/training/app-links/verify-android-applinks).
2. **Give the link to your Pavilion Payments representative.** Plaid only accepts links that have been registered with it, and Pavilion does
   that registration. Finicity needs no registration.

Things to know:

- **Your app needs no code to continue the session.** When the bank's app opens the link, Android starts `BankReturnActivity`, which only brings
  your app forward and closes; the Auth Tab with VIP Connect is still open underneath, where the patron left it. Do not close or restart the tab
  when the link arrives. This return has been tested on an Android emulator with Mastercard's FinBank test app, in the Custom Tab fallback
  and with the domain approved by hand (see the next point); it has not yet been tested with a verified App Link, in an Auth Tab or on a phone.
- **Testing before your `assetlinks.json` is live.** Until Android has verified your domain, the bank's app opens the link in the browser. On a
  test device you can approve the domain for your app yourself: Settings › Apps › your app › Open by default › Add link, or
  `adb shell pm set-app-links-user-selection --user 0 --package <your applicationId> true <vip.bankReturnHost>`. Patrons' phones need the verified
  App Link; `adb shell pm get-app-links <your applicationId>` shows whether Android has verified it.
- **With Plaid, check the [main documentation](https://developer.vippreferred.com/Guides/native-integration-android)** for what your app does when
  the link arrives.
- **Use a link that only one app claims.** Give your test and production builds different paths.

### Testing with a bank's app

Finicity's test banks include **Finbank OAuth**, which signs the patron in through Mastercard's **FinBank** test app when it is installed. That
lets you test the return from a bank's app without a real bank. Mastercard publishes the app on its
[Connect integration page](https://developer.mastercard.com/open-finance-us/documentation/connect/integrating/): an APK for Android (and a
TestFlight link for iOS). Mastercard says the app is available only in the US and India.

**On an emulator:**

1. Use a system image with Google Play, so Chrome is installed.
2. Download the APK from Mastercard's page and install it: `adb install <path to the APK>`.
3. Check that Android has verified the FinBank app's own links: `adb shell pm get-app-links com.connect.finbankoauth`. If they don't show
   `verified`, run `adb shell pm verify-app-links --re-verify com.connect.finbankoauth` and check again.

**On a phone:**

1. On the phone, open Mastercard's page in Chrome and download the APK. Open the download; when Android asks, allow Chrome to install unknown
   apps (Settings › Apps › Special app access › Install unknown apps). Or turn on USB debugging and use `adb install` as on an emulator.
2. Check the FinBank app's links as in step 3 above.

**Then:** set your bank-return link (and, until your `assetlinks.json` is live, approve its domain as in *Testing before your
`assetlinks.json` is live*), run the sample with **New patron**, and choose **Finbank OAuth** when VIP Connect asks for a bank. The FinBank app
opens for sign-in (it shows its own login page in a browser tab). After you approve, it opens your bank-return link and you are back in the
sample, with VIP Connect where you left it.

Pavilion has run these steps on an emulator; the phone steps have not been run yet.

## How a session ends

Your app is told one of two things: the `returnURL` was reached, or the patron closed the browser session. Neither one tells you whether a
transaction was made.

| What the patron does | What VIP Connect does | What your app receives |
|---|---|---|
| Completes the transaction | Navigates to your `returnURL` | `AuthTabIntent.RESULT_OK`, with the url in `resultUri` |
| Taps **Cancel Deposit**, then **Yes** | Shows a "Logged Out" page with a **Continue** button, and stays there | Nothing yet |
| Then taps **Continue** | Navigates to the same `returnURL` | The same result as a completed transaction |
| Closes the tab | Nothing | `AuthTabIntent.RESULT_CANCELED` |

- **Reaching the `returnURL` means the session ended, not that money moved.** A cancelled deposit followed by **Continue** looks the same as a
  completed one, which is why the sample says "session ended".
- **A closed session can still have a completed transaction**, if the patron closed it after finishing instead of waiting for the return.
- **Confirm the outcome on your server** before you update a balance or show a success message. Please contact your Pavilion Payments
  representative for the right way to do this for your integration.

When the browser falls back to a Custom Tab, the `returnURL` arrives as an intent (`onNewIntent`) instead of `RESULT_OK`. Closing the tab still gives
`RESULT_CANCELED`.

## Running the sample app

The sample launches the VIP Connect flow as a demonstration. It uses fixed test data to create a real session on your operator, so it needs your
operator's values before it can run.

### What you need

- [Android Studio](https://developer.android.com/studio), and an Android phone or emulator running Android 8.0 (API 26) or later with Chrome installed.
- From [operator setup](https://developer.vippreferred.com/Onboarding/operator-setup): your operator's **JWT Secret** and **JWT Issuer**,
  and the name of the test environment your operator is in (such as `cert`). Please contact your Pavilion Payments representative if you need help
  obtaining these values.
- A test patron that exists for your operator, a test SSN from Pavilion, or neither if you use **New patron** (see [The test patron](#the-test-patron)).

### Steps

1. Clone this repository and open it in Android Studio.
2. Open `local.properties` in the project root (Android Studio creates it; create it if it is missing) and add these lines:

   ```
   vip.jwtSecret=<your operator's JWT Secret, exactly as provided (a Base64 string)>
   vip.jwtIssuer=<your operator's JWT Issuer>
   vip.bankReturnHost=<your bank-return host, such as www.yourdomain.com>
   vip.bankReturnPath=<your bank-return path, such as /vip-connect/bank-return>
   ```

   `vip.environment` defaults to `cert`; add `vip.environment=<name>` only to use another test environment. The app calls
   `https://<vip.environment>.api-gaming.paviliononline.io/sdk`. `local.properties` is not checked in, so your values stay out of source control.
3. To test a return from a bank's app, set your own package name and bank-return link, as in [Configure your app](#configure-your-app), and
   install Mastercard's FinBank test app on your emulator or phone (see [Testing with a bank's app](#testing-with-a-banks-app)). With the
   placeholders the sample runs, but a bank's app cannot return the patron to it.
4. If you are not using the built-in test patron, replace its values in `VIPSessionUrlViewModel.kt` (see [The test patron](#the-test-patron)).
5. Choose your phone or emulator and run the `app` configuration.
6. On the home screen, choose **Existing patron** or **New patron**, and tap **Launch VIP SDK**. VIP Connect opens in an Auth Tab.
7. Complete or cancel the transaction in VIP Connect. When VIP Connect navigates to `closevip://done`, the tab closes by itself and the home screen
   shows "VIP Connect session ended." VIP Connect uses the same `returnURL` after a finished transaction and after a cancelled one, so this
   message does not by itself mean a transaction was made.

### If it doesn't start

| What you see | Cause |
|---|---|
| "Session Creation Failed" | The message says which: the values are missing from `local.properties`, the API rejected them, the test patron does not exist for your operator, or no patron was found for the test SSN. Rebuild after changing `local.properties` |

### The test patron

The switch above the launch button picks the patron for the next session:

- **Existing patron** (the default): a patron who is already enrolled. Leave **Test SSN** empty to use the built-in test patron (below), or
  enter a test SSN that Pavilion gave you for a patron pre-loaded in the test environment. The sample finds that patron with an
  [account lookup](https://developer.vippreferred.com/Resources/API%20Library/account-lookup) (`IdType` `SS`) and creates the session with the
  VIP card number and date of birth it returns. The field is masked, and the SSN is never logged or saved. In your own app, run the lookup on
  your backend, never in the app.
- **New patron**: a patron VIP Preferred hasn't seen, who enrolls in the session. The sample makes a different one every time, with a new
  `patronID` and a made-up test ID number (`5555` followed by five random digits), and creates the session with
  [`patronsession/new`](https://developer.vippreferred.com/Resources/API%20Library/patron-session-new). Use it to go through enrollment and link a
  bank account from scratch. The values are in `newPatronSessionRequest` in `VIPSessionUrlViewModel.kt`. They are test values for a test
  environment: your app sends the patron's own details from your backend.

The built-in test patron's values are in `ExistingPatron.builtIn` in `VIPSessionUrlViewModel.kt`:

| Field | Value |
|---|---|
| `patronID` | `cb7c887d-6687-4aa5-a664-31cf6c810df7` |
| `vipCardNumber` | `7210806973` |
| `dateOfBirth` | `04/15/1980` |

The session is created with [`patronsession/existing`](https://developer.vippreferred.com/Resources/API%20Library/patron-session-existing), so the patron must
already exist for your operator in the environment you chose. If this patron does not exist for your operator, replace the three values with a
patron of your own, enter a test SSN from Pavilion, or use **New patron**.

The same file sets the rest of the request: a 10.00 deposit, a new `transactionID` for every session, `productType` `0` and the `returnURL`
`closevip://done`.

## Building your own app

The sample is a starting point for the browser-session code, not for the session-creation code.

While this sample app creates its JWT token locally and accesses VIP Mobility APIs directly, this is NOT a recommended practice for production apps!
Your app should not have access to your operator secrets, and should use a more secure method of obtaining a session id such as getting it from a backend
service that holds the secret values and acts as a middle layer between the app and VIP Connect's APIs.

Before you ship:

- **Move token signing and session creation to your backend.** It holds the operator secret, calls `patronsession/existing` or `patronsession/new`
  (and the account lookup, if you use it), and returns only the session id to the app.
- **Send real patron and transaction data** in place of the built-in patron, the fixed 10.00 amount and the generated `transactionID`.
- **Choose your own `returnURL` scheme**, unique to your app, and change it in every place listed under
  [Returning to the app from VIP Connect](#returning-to-the-app-from-vip-connect).
- **Keep the browser session and private mode.** Do not replace it with a WebView.
- **Use your own bank-return App Link**, verified for your app and registered with Pavilion, as in [Configure your app](#configure-your-app).
- **Point at your production environment** once your operator is set up there.

What you can copy as-is: `authTabLauncher`, `launchVipConnect` and `handleReturnUrl` in `MainActivity.kt`, `BankReturnActivity.kt`, and the two
intent filters and the `singleTask` setting in `AndroidManifest.xml`.
