# Prép TEF / TCF Canada

An Android app for preparing for the **TEF Canada** and **TCF Canada** French tests (Express Entry, PR, citizenship).

## What's inside
- **Lessons** (A1 → B2 + exam guides): grammar and vocabulary from class notes, worksheets and a beginner book, with mistakes corrected and marked ⚠️.
- **Flashcards** with spaced repetition (SM-2). Every lesson example becomes a card, and you can tap to hear it.
- **Quizzes & worksheets** with full answer keys: multiple choice, typed answers with accent checking, and self-checked translations.
- **Reading & listening** in exam style. Listening is read aloud by the phone's French (Canada) voice.
- **Writing** (TEF sections A/B, TCF tasks 1–3) with a timer, word count, examiner checklist and model answers.
- **Speaking** with a timer, speech recognition so you can see what the phone understood, and model answers.
- **Mock exams**: 1 half-length and 5 full-length (40 reading + 40 listening questions each), timed, with an estimated TEF score and NCLC level.
- **B1–B2 vocabulary**: 30 decks (exam themes, verbs with à/de, idioms, workplace phrases, faux amis…), about 2,900 cards.
- **My mistakes**: every wrong answer from quizzes, reading, listening and mocks, with weak topics linked to lessons, to retry until right.
- **Study plan**: exam date countdown, daily checklist, mock frequency by phase, daily reminder notification.
- **Dictation**: hear a sentence, type it, see each word marked right / accent / wrong.
- **Backup** export/restore of all progress, and light/dark theme.
- **In-app update popup**: the app checks the latest GitHub release when it opens.

## Install
Download the latest `.apk` from [Releases](../../releases/latest) and open it on your phone (allow "install unknown apps" for your browser).

## Publish an update
```bash
./release.sh 1.1 "Added mock exam 2"
```
This bumps the version, runs the tests, builds a signed APK, pushes, and creates the GitHub release. The release must be signed with the same key (`C:/Users/hp/android-build-tools/frenchprep.keystore`, never committed). **Back up that file and `frenchprep-signing.properties`.** Without them, updates can't install over the existing app.

## Content
JSON files in `app/src/main/assets/`: `lessons_*.json`, `cards*.json`, `quizzes_*.json`, `reading*.json`, `listening.json`, `writing.json`, `speaking.json`, `mock*.json`. Add content there and run `./gradlew testDebugUnitTest` to validate it.

## Audio

All French is played by the app's speech engine (`Speech.kt`). When the optional **natural voice pack** is installed
(Voices & audio screen), lines are played from recordings; anything not recorded uses the phone's text-to-speech.

To rebuild the pack after adding content, see `tools/make_voices.py` (Piper, offline, no account needed), then bump
`VoicePack.VERSION` and upload `voices-vN.zip` to a pre-release tagged `voices-vN`.

Credits: recordings made with [Piper](https://github.com/rhasspy/piper). Voice "siwis": SIWIS French Speech Synthesis
Database, University of Edinburgh, CC BY 4.0. Voices "Pierre" and "Jessica": UPMC / MaryTTS, CC BY-SA 4.0.
The voice pack is shared under CC BY-SA 4.0.
