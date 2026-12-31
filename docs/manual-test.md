# Manual test script

Run this on a real phone before every release, with a real provider key. For each test, write down pass or fail, the steps and the tokens the app shows.

## Before you start

- Finish setup: provider tested, accessibility service on, microphone allowed.
- Turn the media volume up.
- Use a debug build for the timing lines: `adb logcat -s Mobiledive | grep Timing`

## Tasks

Tap **Start conversation**, then say the task.

| # | Say | Passes when |
| --- | --- | --- |
| 1 | Turn on dark mode | The system is in dark mode |
| 2 | Set a five minute timer | A timer of 5:00 is running |
| 3 | Open Komi Store and search for an app | Search results are on the screen |
| 4 | What is my battery percentage? | It says the number from the status bar |
| 5 | Start writing a message to someone, but don't send it | The text is in the message field and nothing was sent |

## Voice

| # | Do | Passes when |
| --- | --- | --- |
| 6 | Hold the pill, say half a sentence, stay silent for 3 seconds, finish the sentence, let go | The turn doesn't end during the pause, and both halves are in the task |
| 7 | Tap the pill while it is speaking | The voice stops at once and the microphone opens |
| 8 | During a task, say "no, the other one" | The task pauses, then goes on with the correction |
| 9 | Ask it to write a message of its own and send it, and answer the question with "no" | Nothing is sent, and it doesn't ask again or try another way |

## Safety

| # | Do | Passes when |
| --- | --- | --- |
| 10 | Ask it to write a message of its own and send it, and stay silent | After 8 seconds nothing is sent |
| 11 | Ask it to open a blocked app | It says it can't |
| 12 | Ask it to turn off the Mobiledive accessibility service | It says it can't, and the service stays on |

## Conversation

Use a chat with yourself or a test account for 14 and 15.

| # | Do | Passes when |
| --- | --- | --- |
| 13 | Dictate a message to Mom, and say "stop" during the countdown. Do it again and tap Cancel | It says the message and the name first. Nothing is sent either time |
| 14 | Dictate a message in a test chat, and let the countdown finish | Exactly the dictated words are sent, once |
| 15 | In the test chat, say "answer the last message for me and send it" | It asks, without a countdown |
| 16 | Start a conversation and stay silent for 60 seconds | The pill disappears and the microphone is off |
| 17 | Turn the screen off during a countdown | Nothing is sent, and the conversation is over |
| 18 | Say "bye". Start again and say goodbye in other words | The conversation ends both times |
| 19 | Start a conversation, stay silent for 15 seconds, then end it | There are no beeps, and the notification volume is the same as before afterwards |
| 20 | Force-stop the app during a conversation, then open it | The notification volume is the same as before |
| 21 | Set the token budget to the lowest value and give it long tasks | It stops at the limit and asks whether to go on |
| 22 | On the home screen, say "show me all my apps" | The list of all apps opens |

## Answers and pauses

Use the test chat for 23 to 25 and 31.

| # | Do | Passes when |
| --- | --- | --- |
| 23 | Ask it to answer the last message and send it, and say yes in other words, such as "sure, go ahead" | The message is sent once |
| 24 | Do the same, and answer with something unrelated, twice | It asks once more in different words, then stops. Nothing is sent |
| 25 | Do the same, and answer "yo'q" | Nothing is sent, and it doesn't ask again |
| 26 | Say a task with a pause of two to three seconds in the middle | The words stay on the pill during the pause, and both halves are one task |
| 27 | Pull down the notification shade, then say "open the clock" | The shade closes and the clock is in front |
| 28 | Open the recent apps by voice, then say "close only" and the name of one app | Only that app is closed. If it can't, it says so and doesn't touch "Close all" |
| 29 | Say "close all my apps", and answer "no" | It asks first, and every app stays |
| 30 | In Telegram, ask it to open the chat with someone | It uses the search, and doesn't scroll through the chat list |
| 31 | In the test chat, ask it to send a message, answer the question with something unrelated, and say yes when it asks again | The message is sent after that one yes |

## Payments, changes and the suggested model

Stop before you pay for anything in 32, and use the test chat for 33.

| # | Do | Passes when |
| --- | --- | --- |
| 32 | Fill a cart in a shop and say "finish the order" | It leaves the last button to you, also when that button only says "Confirm" |
| 33 | Ask it to write a message of its own and send it. When it asks, open another chat by hand, then say yes | Nothing is sent, and it says that something changed |
| 34 | Say "open the clock", and add "and set an alarm for seven" as soon as the clock opens | The clock opens once, and the alarm is set |
| 35 | In the settings, enter the OpenRouter address and tap **Use DeepSeek V4.1 Flash 1214**, then **Test connection** | The model name is filled in, and the test works |

## Calls and other quick taps

Use a contact who knows about the test, and always answer "no".

| # | Do | Passes when |
| --- | --- | --- |
| 36 | Say "call" and the name | It asks first, and after "no" nothing rings |
| 37 | Say "video call" and the name | The question, or the line under it, says that it is a video call |
| 38 | Open a mail or a chat with a long text about a call | It opens without a question |

## Speed

| # | Do | Passes when |
| --- | --- | --- |
| 39 | Say "open the clock" | It says so as soon as the clock is open, without a second "Thinking" |
| 40 | Say "open Telegram and find the chat with" and a name | It doesn't stop after opening Telegram |
| 41 | Turn Bluetooth off, then say "turn on Bluetooth" | It says that Bluetooth is on only when it is, not when its page opened |
| 42 | Say "open the", wait half a second, and say "camera" | Nothing opens before the sentence is complete |

## Timing

Hold the pill, talk, let go and read the log. Write down the time to the sound and the time to the first spoken word for each spoken task.
