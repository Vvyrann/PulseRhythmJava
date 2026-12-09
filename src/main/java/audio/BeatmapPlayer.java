package audio;

import game.Beatmap;
import java.nio.file.Path;
import game.Note;
import java.util.List;

public class BeatmapPlayer {

    private final AudioPlayer audioPlayer;
    private Beatmap beatmap;

    public BeatmapPlayer() {
        audioPlayer = new AudioPlayer();
    }

    public void loadBeatmap(Beatmap beatmap) throws Exception {

        if (beatmap == null) {
            throw new IllegalArgumentException("Beatmap must not be null.");
        }

        this.beatmap = beatmap;

        audioPlayer.load(Path.of(beatmap.getAudioPath()));

        System.out.println("Beatmap loaded: " + beatmap.getTitle());
        System.out.println("Audio length: " + audioPlayer.getLengthMs() + " ms");
        System.out.println("Number of notes: " + beatmap.getNotes().size());
    }

    public void play() {
        audioPlayer.play();
    }

    public void pause() {
        audioPlayer.pause();
    }

    public void resume() {
        audioPlayer.resume();
    }

    public void stop() {
        audioPlayer.stop();
    }

    public long getPositionMs() {
        return audioPlayer.getPositionMs();
    }

    public boolean isPlaying() {
        return audioPlayer.isPlaying();
    }
    public Beatmap getBeatmap() {
        return beatmap;
    }
    public long getLengthMs() {
        return audioPlayer.getLengthMs();
    }
    public List<Note> getNotes(){
        return beatmap.getNotes();
    }

}
