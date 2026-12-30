<div align="center">

<br/><img src="media-resources/app_icon.png" width="200" alt="Mobiledive app icon" />

# Mobiledive

</div>

Mobiledive is an Android app that lets you control your phone by voice. Start a conversation, and a small pill at the top of the screen listens. Say what you want. A language model reads the screen through an accessibility service and taps, types, scrolls and swipes for you, one step at a time.

You bring your own API key. The app talks to the provider you pick, directly from your phone. There is no Mobiledive server.

This is v0.1, an early version. Watch what it does, and keep the stop button on the pill in reach.

## What it does

- **Start conversation** closes the app and opens the pill. The microphone stays open, so you can give one task after another without touching the phone. It closes only while the app speaks.
- The conversation ends when you say goodbye in any way, tap the X, turn the screen off, or say nothing for 60 seconds while it waits for you.
- The pill shows every step and the tokens used. It grows for results and questions, then shrinks again.
- Says in a few words what it is doing. Tap the pill to silence it and talk at once.
- Lets you finish. A short pause doesn't split your sentence, and the pill keeps showing what it has heard while it listens.
- Starts each task on a clear screen. It closes the notification shade, the recent apps or a dialog that the last task left open.
- Takes corrections. Say "no, the other one" during a task, or "stop" to end the task.
- In noisy places, hold the pill while you talk. A pause doesn't end your turn until you let go.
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

Every step of a task is one request to your provider, billed to your account. The pill shows the tokens used in this conversation. A task may take up to 100 steps and a conversation up to 500,000 tokens, and you can change both in settings. When either runs out, it stops and asks whether to go on.

## Your data

- During a task, the text on your screen goes to the provider you picked, and nowhere else.
- Your voice goes to the speech recognition service of your phone. Mobiledive asks for on-device recognition where Android 12 or newer offers it. Otherwise the service may use the internet.
- On Android 13 and newer, the names of your apps go to that speech service as hints, so it recognizes them better. Contact names go along only if you allow contacts in settings.
- When your answer to a safety question isn't a plain yes or no, only the question and your words go to your provider, to find out what you meant.
- API keys are encrypted with the Android Keystore and never logged.
- Release builds don't log screen text.

## Safety rules

- **It asks first.** Before it taps anything labelled with a word such as send, delete, install, post or confirm, it asks you out loud and on the pill. You can edit the list, which also covers Russian. Pressing Enter asks too when it could send something.
- **Only a clear yes counts.** A plain yes or no in English, Russian or Uzbek is decided on the phone. For any other answer, a separate request sees only the question and your words, and says yes, no or unclear. Unclear counts as no, and so do eight seconds of silence. After a no it doesn't ask again. After an unclear answer it may ask once more, in different words, and then it stops. The Allow and Deny buttons always work.
- **It doesn't reach for more than you asked.** When a step fails, it is told to say so and ask, not to try something bigger. Buttons such as "Close all" and "Clear all" are on the list of words it asks about.
- **What you asked for yourself gets a countdown instead.** If you named the person and said the message, it says "Sending 'on my way' to Mom" and sends after five seconds. The same goes for a delete you asked for, but only when the screen says that the item goes to the trash or can be undone. Tap Cancel or say "stop" to prevent it. Turning the screen off cancels it too. If the app isn't sure that the name, the words or the recording match, it asks.
- **Payments, passwords and security settings are your part.** It asks you to do them on the phone and to say "done", and then goes on.
- **It never types into password fields.**
- **Blocked apps stay private.** The agent can't open, read or tap in them, and their text is not sent to the provider. Banking, payment and password apps it recognizes start out blocked. It can't recognize all of them, so check the list in settings.
- **It can't change its own permissions.** Accessibility settings, security settings, permission dialogs and Mobiledive itself are always off limits.

These rules lower the risk but don't remove it. A model can misread a screen, and text on a screen can try to trick it. The word check only sees labels, so a button with a harmless name can still do something important.

## Limits

- It sees only what apps expose to accessibility services. Most games, and apps with poor accessibility support, are partly or fully invisible to it.
- Telegram doesn't give accessibility services the names in its chat list, so Mobiledive can't read that list. It uses Telegram's search instead, which it can read.
- It can see whether Enter searches or sends only on Android 13 and newer. On older versions it goes by the labels of the field, and asks when they don't say "search".
- It can't read screens that hide their content from accessibility services, or anything that exists only as a picture.
- Android's speech recognition isn't made for listening all the time. An open conversation uses more battery and data than holding a button.
- Some speech recognizers make a sound every time they start again, about every five seconds of silence. Mobiledive mutes notification sounds during a conversation to stop that, so you won't hear other notifications either. Calls and alarms still ring. On phones where the ringtone and notifications share one volume, it mutes nothing, and you may hear the sounds.
- An open microphone hears everyone. A TV or another person can give it a task or a correction, so end the conversation when you don't need it.
- Android's Advanced Protection mode doesn't allow accessibility services like this one.
- Pressing Enter in a text field needs Android 11 or newer.
- Notifications from blocked apps are visible to it when it opens the notification shade.
- It isn't on Google Play, because of Google's policy on the Accessibility API.
- The app is in English only, although you can talk to it in other languages.

## Known issues

- If you force-stop Mobiledive during a conversation, notification sounds stay muted. They come back when you open the app again, when its accessibility service starts again, or when you turn the notification volume up yourself. The same goes for uninstalling it during a conversation, except that only the volume keys or settings bring them back then.
- The step and token limits, payments and undoable deletes are only covered by unit tests and scripted runs so far, not by real speech.

## Next steps

Planned for v0.2:

- a voice activity detector that starts the speech recognizer only when someone speaks. It would remove the beeps and the need to mute notifications, and save battery and data
- short notes that it keeps during a task, so it remembers what it saw on earlier screens
- reading the names in Telegram's chat list, which Telegram gives to accessibility services only when a row is selected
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

## License

[Apache License 2.0](LICENSE)

Built with LLM assistance.
