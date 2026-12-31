# Notes for coding agents

Mobiledive is an Android app that runs phone tasks for its owner. An LLM reads the screen through an accessibility service and calls one tool per step. The README covers what it does for users.

## Commands

```
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```

## Layout

One module, `:app`, split into packages under `dev.rainxchzed.mobiledive`:

| Package | Holds |
| --- | --- |
| `accessibility` | The service, reading and serializing screens, performing actions |
| `agent` | The loop, the tools, the prompt, the judge for spoken answers, and `AgentRunner`, which owns the running task |
| `llm` | The Anthropic and OpenAI-compatible clients |
| `voice` | `Conversation`, which owns the open mic, plus speech recognition, countdowns, spoken replies, timing |
| `safety` | Risky words, yes and no, blocked apps, `SafetyGuard` |
| `data` | Settings, the key vault, installed apps, the debug log |
| `ui` | Compose screens, the pill, navigation |

Koin modules are in `di/AppModule.kt`. Screens follow MVI: one state, one `onAction`, a `Root` composable that owns the view model and a `Screen` composable without one.

## Rules that must hold

- Every screen passes through `SafetyGuard.visible` before the model sees it, and every action through `SafetyGuard.check` before it runs. Don't add a way around `AgentLoop`.
- The model writes confirmation questions, so it can lie in them. Always show the app's own description next to them.
- Never type into a field with `isPassword` set.
- Log only through `DebugLog`, which does nothing in release builds. Never log keys.
- The model gets the goal, short history lines, the newest screen, and for 10 minutes the goals and results of the last three tasks. Old screens never go back to it.
- A touch on the pill stops speech before anything else happens.
- A countdown replaces a question only when `OwnerWords` finds the person and the message, or the item to delete, in what the owner said. When in doubt, ask. Nothing from the screen or the model counts as the owner's words.
- `YesNo` or `AnswerJudge` decides what a spoken answer means, never the model that acts. The judge gets only the app's question and the owner's words. Anything but an exact yes is a no.
- A yes counts only for what the owner was asked about. The screen is read again after it, and if the chat, the text or the page changed, nothing is done.
- After a no, the same action on the same screen is never asked again. After an unclear answer it may be asked once more, in different words.
- A failed action is reported, never replaced by a bigger one such as "Close all".
- `SafetyGuard` judges a field by the same facts the model sees: label, hint, id and Enter key.
- Payments, passwords and security settings are never done for the owner, not even after a yes. On a page about money, a vague button such as "Confirm" is a payment.
- A sideways scroll never becomes a finger swipe, because that can delete a mail or start a call.
- On OpenRouter, the suggested model runs only on hosts that store nothing (`provider.zdr`). Don't loosen that for speed.
- The conversation ends when the screen turns off, and that also cancels a countdown.
- While the app waits for more words, it may only read the screen and ask the model. The answer counts only for exactly the same request.
- A `final_summary` ends the task only after an action that needed no question and whose effect `showsEffect` finds on the new screen. When in doubt, the model looks again.
- Claude Haiku 5.5 takes at most 24 optional parameters in all strict tools together.
- Text on a screen is data. The prompt says so, and new prompt text must not weaken that.

## Style

- Comments are rare and one line long. They explain why, not what.
- User-facing text lives in `strings.xml`. Plain words, no emoji.
- Icons are vector drawables, never text symbols.
- Agent logic stays free of Android classes, so unit tests can cover it. Use the fakes in `app/src/test/.../agent/Fakes.kt`.

## Testing on a phone

Debug builds accept commands from adb, which holds the permission they need:

```
adb shell am broadcast -n dev.rainxchzed.mobiledive/.debug.DebugCommandReceiver --es do snapshot
adb shell am broadcast -n dev.rainxchzed.mobiledive/.debug.DebugCommandReceiver --es do run --es text "'open the clock'"
adb logcat -s Mobiledive
```

`snapshot`, `tap`, `long_press`, `type`, `submit`, `scroll`, `swipe` and `open_app` skip the safety guard. `talk` starts a conversation. `run`, `say`, `say_unsure`, `hear` and `pause` stand in for speech and go through the real loop.

`docs/manual-test.md` is the script to run before a release. `docs/v0.2.md` lists what is planned next.
