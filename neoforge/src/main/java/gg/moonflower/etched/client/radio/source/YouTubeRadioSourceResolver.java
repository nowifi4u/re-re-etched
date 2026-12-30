package gg.moonflower.etched.client.radio.source;

import gg.moonflower.etched.client.radio.RadioFailure;
import gg.moonflower.etched.common.youtube.YouTubeLink;

import java.net.URI;
import java.util.List;

public final class YouTubeRadioSourceResolver implements RadioSourceProgramResolver {
    @Override public boolean supports(URI input) {
        return YouTubeLink.isProvider(input);
    }

    @Override public RadioSourceProgram resolveProgram(URI input, RadioResolveContext context)
            throws RadioSourceException {
        context.cancellation().throwIfCancelled();
        var video = YouTubeLink.parse(input).orElseThrow(() -> new RadioSourceException(
                RadioFailure.Code.INVALID_URL, false, "Expected a single YouTube video", null));
        var track = new RadioSourceProgram.Track(video.page(), video.music() ? "YouTube Music" : "YouTube",
                next -> new RadioResolvedSource(video.page(), RadioResolvedSource.Format.MP3,
                        YouTubeInputStream.open(video.id(), next.cancellation())));
        return new RadioSourceProgram(RadioSourceProgram.Kind.SERVICE_TRACKS, video.page(), List.of(track));
    }
}
