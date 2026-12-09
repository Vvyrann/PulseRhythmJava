package audio;

import javax.sound.sampled.Clip;
import java.nio.file.Path;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.Mixer;

public class AudioPlayer {
    private Clip clip;
    private Path audioPath;
public void load(Path audioPath) throws UnsupportedAudioFileException, IOException, LineUnavailableException {

    System.out.println("NEW AUDIO PLAYER VERSION RUNNING");

    close();

    this.audioPath = audioPath;

    try (AudioInputStream sourceStream =
            AudioSystem.getAudioInputStream(audioPath.toFile())) {

        AudioFormat sourceFormat = sourceStream.getFormat();
        System.out.println("Source format: " + sourceFormat);

        AudioFormat decodedFormat = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                sourceFormat.getSampleRate(),
                16,
                sourceFormat.getChannels(),
                sourceFormat.getChannels() * 2,
                sourceFormat.getSampleRate(),
                false
        );
                System.out.println("Requested PCM format: " + decodedFormat);


        try (AudioInputStream decodedStream =
                AudioSystem.getAudioInputStream(decodedFormat, sourceStream)) {

            Mixer.Info speaker = null;

for (Mixer.Info info : AudioSystem.getMixerInfo()) {
    if (info.getName().equals("Speakers (Realtek(R) Audio)")) {
        speaker = info;
        break;
    }
}

if (speaker == null) {
    throw new LineUnavailableException("Realtek speakers not found!");
}

clip = AudioSystem.getClip(speaker);

            System.out.println("Opening audio clip...");
            clip.open(decodedStream);
            System.out.println("Audio clip opened successfully!");
        }

    } catch (UnsupportedAudioFileException | IOException | LineUnavailableException e) {
        close();
        throw e;
    }
}
public void play() {
    if (clip != null) {
        System.out.println("Clip loaded: " + clip.isOpen());
        System.out.println("Audio length: " + getLengthMs() + " ms");

        clip.start();

        System.out.println("Clip running: " + clip.isRunning());
    } else {
        System.out.println("No audio clip loaded!");
    }
}
    public void pause(){
        if (clip != null && clip.isRunning()){
            clip.stop();
        }
    } 
    public void resume(){
        if(clip != null && !clip.isRunning()){
            clip.start();
        }
    }
    public void stop(){
        if(clip != null){
            clip.stop();
            clip.setFramePosition(0);
        }
    }
    public boolean isPlaying(){
        return clip != null && clip.isRunning();
    }
    public long getPositionMs(){
        if (clip == null){
            return 0;
        }
        return clip.getMicrosecondPosition() / 1000;
    }
    public long getLengthMs(){
        if (clip == null){
            return 0; 
        }
        return clip.getMicrosecondLength() / 1000;
    }
    public void close(){
        if (clip != null){
            clip.stop(); 
            clip.close();
            clip = null;
        }
    }
}
