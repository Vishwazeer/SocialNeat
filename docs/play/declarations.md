# Play Console answers

Check each answer against the wording Play Console shows before you submit it.

## Accessibility API declaration

- **Is the app an accessibility tool for people with disabilities?** No. `isAccessibilityTool` is not set.
- **What is it used for?** App functionality: a digital wellbeing app that limits Instagram.
- **Description to paste:**

> SocialNeat helps people limit their own use of Instagram. When the user opens Instagram, SocialNeat asks why, which sections to show and for how long. The AccessibilityService API is used to detect which Instagram section is on screen, draw covers over the sections the user switched off, go back from or mute those sections, stop a swipe to the next reel, and return to the home screen when the user's own time limit ends. Each action follows a fixed rule the user chose for that session.
>
> The service receives events from com.instagram.android only. While Instagram is open it also reads the package names of visible windows, to detect that the user has left. Screen content is processed in memory on the device and is never stored, transmitted or shared. This version has no internet permission.
>
> A full-screen disclosure explains this before the accessibility settings open. The service does nothing until the user taps "Agree and continue". The user can turn it off at any time in Android's settings; SocialNeat does not prevent that or uninstalling.

- **Video:** see below.

## Video to record (about a minute)

1. Open a freshly installed SocialNeat. Scroll slowly through the whole disclosure.
2. Tap **Agree and continue** and switch on SocialNeat focus blocker.
3. Open Instagram, choose **Watch stories** and a time, then start.
4. Show the covered feed and a locked Reels tab, then leave Instagram.

Use an account with nothing private on screen. Upload the video to YouTube as unlisted and paste the link.

## Data safety

- Collects or shares user data: **No**. All processing is on the device and nothing is sent.
- The daily limit, minutes used and the number of times you closed on time stay on the phone.

## App access

No login to SocialNeat. Note for the reviewer:

> Instagram must be installed and signed in to see the covers. Open SocialNeat, accept the disclosure, turn on SocialNeat focus blocker in Accessibility settings, then open Instagram.

## Other forms

- Ads: none
- Target audience: 18 and over is the simplest choice
- Content rating: utility app, with no user content, violence, gambling or purchases
- News, health, finance and government app: no

## Order of steps

1. Create the developer account and finish identity checks.
2. Create the app. The package name `app.socialneat` can't be changed later.
3. Upload the bundle to **Internal testing**, add your own Google account as a tester and install from the link it gives you.
4. Uninstall the GitHub copy first. Play signs its own copy, so one can't replace the other.
5. Check that your banking apps open.
6. For a new personal account, run a **closed test** with at least 12 testers who stay opted in for 14 days in a row, then apply for production access.
