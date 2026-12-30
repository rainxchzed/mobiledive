# Mobiledive

Mobiledive is an Android app that lets you control your phone by voice. Hold the round button, say what you want, and let go. A language model reads the screen through an accessibility service and taps, types and scrolls for you, one step at a time.

You bring your own API key. The app talks to the provider you pick, directly from your phone. There is no Mobiledive server.

This is v0.1, an early version. Watch what it does, and keep the Stop button in reach.

## What it does

- Works in any app from a floating button. The status line shows every step, and Stop ends the task at once.
- Listens for as long as you hold the button. A pause in the middle of a sentence doesn't end your turn.
- Says in a few words what it is doing. Tap the button to silence it.
- Takes corrections. Hold the button during a task and say "no, the other one".
- Asks before it sends, pays, deletes, installs or does something similar.
- Takes typed tasks too, on the home screen of the app.

## Setup

You need Android 8.0 or newer and an API key.

1. Install the APK and open Mobiledive.
2. Pick a provider and enter your key. **Test connection** makes one small request to check it.
   - **Anthropic:** create a key in the Claude Console. Sonnet 5.6 is the default, and Haiku 5.5 is cheaper.
   - **OpenAI-compatible:** enter a base URL, a model name and a key. This works with services such as OpenRouter, DeepSeek and Kimi, and with a server on your own network. The model must support function calling.
   - **OpenRouter example:** the base URL is `https://openrouter.ai/api/v1`, and the model name is `anthropic/claude-sonnet-5.6` or `anthropic/claude-haiku-5.5`.
3. Turn on the Mobiledive accessibility service. Android 13 and newer block this at first for apps installed outside Google Play. Try to turn it on once, then open **App info**, tap the menu in the top corner, pick **Allow restricted settings**, and try again.
4. Allow the microphone, or skip this and type your tasks.

Every step of a task is one request to your provider, billed to your account. The app shows how many tokens each task used, and a step limit stops a task that goes nowhere.

## Your data

- During a task, the text on your screen goes to the provider you picked, and nowhere else.
- Your voice goes to the speech recognition service of your phone. Mobiledive asks for on-device recognition where Android 12 or newer offers it. Otherwise the service may use the internet.
- API keys are encrypted with the Android Keystore and never logged.
- Release builds don't log screen text.

## Safety rules

- **It asks first.** Before it taps anything labelled with a word such as send, pay, buy, delete, install, post or confirm, it asks you out loud and in the bubble. You can edit the list, which also covers Russian. Pressing Enter asks too when it could send something.
- **Only a clear yes counts.** The spoken answer must be a single yes or no, in English or Russian. After anything else, or eight seconds of silence, it does nothing. The Allow and Deny buttons always work.
- **It never types into password fields.**
- **Blocked apps stay private.** The agent can't open, read or tap in them, and their text is not sent to the provider. Banking, payment and password apps it recognizes start out blocked. It can't recognize all of them, so check the list in settings.
- **It can't change its own permissions.** Accessibility settings, security settings, permission dialogs and Mobiledive itself are always off limits.

These rules lower the risk but don't remove it. A model can misread a screen, and text on a screen can try to trick it. The word check only sees labels, so a button with a harmless name can still do something important.

## Limits

- It sees only what apps expose to accessibility services. Most games, and apps with poor accessibility support, are partly or fully invisible to it.
- It can't read screens that hide their content from accessibility services, or anything that exists only as a picture.
- Android's Advanced Protection mode doesn't allow accessibility services like this one.
- Pressing Enter in a text field needs Android 11 or newer.
- Notifications from blocked apps are visible to it when it opens the notification shade.
- It isn't on Google Play, because of Google's policy on the Accessibility API.
- The app is in English only, although you can talk to it in other languages.

## Next steps

Not in v0.1, but planned:

- screenshots and vision for screens without readable text
- an MCP server for development
- a hosted option without your own key
- more languages in the app

## Building

You need JDK 17 or newer and the Android SDK.

```
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Release builds are signed when a `keystore.properties` file with `storeFile`, `storePassword`, `keyAlias` and `keyPassword` sits next to `settings.gradle.kts`. Keep it out of git.

The [manual test script](docs/manual-test.md) covers what unit tests can't.

Built with LLM assistance.
