package com.snapvault.app.browser

import android.webkit.JavascriptInterface

/**
 * Detected media item reported from the WebView (JS hooks + request sniffing).
 */
data class SniffedMedia(
    val url: String,
    val kind: String,          // "video" | "audio" | "image"
    val title: String? = null
)

/**
 * JavaScript bridge + injected hooks that watch the page for media:
 *  - <video>/<audio> elements (src, currentSrc, play/pause/seeked events)
 *  - MutationObserver for dynamically added media elements
 *  - performance resource entries (XHR/fetch media requests)
 *  - network requests ending in media extensions (via shouldInterceptRequest)
 */
class MediaSniffer(private val onMedia: (SniffedMedia) -> Unit) {

    @JavascriptInterface
    fun onMediaDetected(url: String, kind: String, title: String?) {
        if (url.isBlank()) return
        onMedia(SniffedMedia(url, kind, title?.ifBlank { null }))
    }

    companion object {

        val HOOK_JS = """
            (function() {
              if (window.__snapvaultHooked) return;
              window.__snapvaultHooked = true;
              var seen = {};
              function report(url, kind, title) {
                if (!url || url.indexOf('blob:') === 0 || url.indexOf('data:') === 0) return;
                if (seen[url]) return;
                seen[url] = true;
                try { SnapVaultBridge.onMediaDetected(url, kind, title || document.title || ''); } catch(e) {}
              }
              function scan() {
                var vids = document.querySelectorAll('video');
                for (var i = 0; i < vids.length; i++) {
                  var v = vids[i];
                  report(v.currentSrc || v.src, 'video', document.title);
                  var sources = v.querySelectorAll('source');
                  for (var j = 0; j < sources.length; j++) report(sources[j].src, 'video', document.title);
                }
                var auds = document.querySelectorAll('audio');
                for (var k = 0; k < auds.length; k++) report(auds[k].currentSrc || auds[k].src, 'audio', document.title);
              }
              var origPlay = HTMLMediaElement.prototype.play;
              HTMLMediaElement.prototype.play = function() {
                report(this.currentSrc || this.src, this.tagName === 'AUDIO' ? 'audio' : 'video', document.title);
                return origPlay.apply(this, arguments);
              };
              var desc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
              if (desc && desc.set) {
                Object.defineProperty(HTMLMediaElement.prototype, 'src', {
                  set: function(val) { report(val, this.tagName === 'AUDIO' ? 'audio' : 'video', document.title); desc.set.call(this, val); },
                  get: desc.get
                });
              }
              document.addEventListener('play', function(e) {
                var t = e.target;
                if (t && t.tagName && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) {
                  report(t.currentSrc || t.src, t.tagName === 'AUDIO' ? 'audio' : 'video', document.title);
                }
              }, true);
              var mo = new MutationObserver(function() { scan(); });
              mo.observe(document.documentElement, { childList: true, subtree: true });
              setInterval(scan, 3000);
              scan();
            })();
        """.trimIndent()

        /** Returns true when a request URL looks like a media file. */
        fun mediaKindFor(url: String): String? {
            val path = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mov") ||
                    path.endsWith(".mkv") || path.endsWith(".m3u8") || path.endsWith(".mpd") -> "video"
                path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".aac") ||
                    path.endsWith(".ogg") || path.endsWith(".wav") -> "audio"
                path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") ||
                    path.endsWith(".webp") || path.endsWith(".gif") -> "image"
                else -> null
            }
        }
    }
}
