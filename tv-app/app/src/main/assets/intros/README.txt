Drop intro audio here to ship it inside the APK.

The file is referenced from an IntroSpec as:

    audio = IntroAudio(source = IntroAudioSource.Asset("intros/my-intro.wav"))

Supported by SoundPool: WAV is the safe choice (16-bit PCM). OGG usually works.
MP3 is unreliable on Android TV, so convert it first:

    ffmpeg -i my-intro.mp3 -ar 44100 -ac 2 -c:a pcm_s16le intros/my-intro.wav

Keep launch sounds short. The intro holds the mark for ~1.2 s after the audio
ends, so anything over about 10 s starts to feel like a wait rather than a
greeting.