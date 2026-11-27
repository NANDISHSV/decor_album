# YouTube videos on albums

The app reads optional YouTube metadata from each Firestore document in
`events/{eventId}`. To show a **Watch video** action on an album's photo screen,
set:

```text
youtubeVideoId: "VIDEO_ID"
youtubeVideoTitle: "Optional display title"
```

`youtubeVideoId` is the 11-character ID from a YouTube link, such as the value
after `v=` in `https://www.youtube.com/watch?v=VIDEO_ID`. The title is optional.
When tapped, the action opens the video in YouTube or the device's browser.

The app does not upload videos or embed playback. Upload and manage the video on
YouTube, then add its ID and optional title to the matching Firestore event.
Leave `youtubeVideoId` empty to hide the action.

