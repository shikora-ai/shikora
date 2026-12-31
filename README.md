# Shikora

An open-source voice assistant for Android that speaks your language and your dialect, and remembers what you tell it.

> **Status: early development.** There is nothing to install yet. The first public version will be v0.1.

## The idea

- **Talk naturally.** Live voice conversation, in the language and dialect you choose.
- **It knows you.** Shikora keeps a memory of what matters to you, so you don't have to repeat yourself.
- **Your memory is yours.** It is stored encrypted on your phone, with an optional encrypted backup in your own Google Drive. We run no server that stores your memory or your voice.

Voice is processed by the AI provider you choose. Your phone talks to that provider directly, using your own API key.

| Provider | Default voice model |
|---|---|
| Google Gemini (default) | `gemini-live-1` |
| OpenAI | `gpt-realtime-2.1-mini` |
| Azure OpenAI | `gpt-realtime-2.1-mini` |

## Build from source

You need a recent version of [Android Studio](https://developer.android.com/studio) with Android SDK 37.

1. Clone this repository and open it in Android Studio.
2. In `local.properties`, set `VOICE_PROVIDER` to `gemini`, `openai` or `azure`, and fill in the matching settings:

   ```properties
   VOICE_PROVIDER=gemini

   # Azure OpenAI
   AZURE_OPENAI_ENDPOINT=https://my-resource.openai.azure.com
   AZURE_OPENAI_API_KEY=
   AZURE_OPENAI_DEPLOYMENT=gpt-realtime-2.1-mini

   # OpenAI
   OPENAI_API_KEY=

   # Gemini
   GEMINI_API_KEY=
   ```

3. Choose the `playDebug` build variant and run the app on a device with Android 10 or newer.

`local.properties` is ignored by Git. Your keys are compiled into debug builds only, so never share a debug APK that you built with them.

### Flavors

| Flavor | Distribution | Application ID |
|---|---|---|
| `play` | Google Play | `app.shikora` |
| `full` | GitHub Releases | `app.shikora.full` |

## License

[Apache License 2.0](LICENSE)
