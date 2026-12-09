package models;

import java.awt.Color;

public class Song {
    private final String title;
    private final String artist;
    private String duration;
    private final String difficultyRange;
    private final String audioPath;
    private int bpm;
    private final Color primaryColor;
    private final Color secondaryColor;
    private boolean extremeUnlocked;

    public Song(String title, String artist, String duration, String difficultyRange,
                int bpm, Color primaryColor, Color secondaryColor) {
        this(title, artist, duration, difficultyRange, bpm, primaryColor, secondaryColor, null);
    }

    public Song(String title, String artist, String duration, String difficultyRange,
                int bpm, Color primaryColor, Color secondaryColor, String audioPath) {
        this.title = title;
        this.artist = artist;
        this.duration = duration;
        this.difficultyRange = difficultyRange;
        this.bpm = bpm;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.audioPath = audioPath;
    }

    public String getTitle() { return title; }
    public String getArtist() { return artist; }
    public String getDuration() { return duration; }
    public void setDuration(String duration) { this.duration = duration; }
    public String getDifficultyRange() { return difficultyRange; }
    public String getAudioPath() { return audioPath; }
    public int getBpm() { return bpm; }
    public void setBpm(int bpm) { if (bpm > 0) this.bpm = bpm; }
    public Color getPrimaryColor() { return primaryColor; }
    public Color getSecondaryColor() { return secondaryColor; }
    public boolean isExtremeUnlocked() { return extremeUnlocked; }
    public void setExtremeUnlocked(boolean unlocked) { extremeUnlocked = unlocked; }
}
