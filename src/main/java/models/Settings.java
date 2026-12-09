package models;

public class Settings {
    private int musicVolume = 80;
    private int sfxVolume = 85;
    private int noteSpeed = 5;
    private int difficultyDisplayIndex;
    private boolean hitEffects = true;
    private int resolutionIndex;
    private boolean fullscreen;

    public int getMusicVolume() { return musicVolume; }
    public void setMusicVolume(int value) { musicVolume = clamp(value, 0, 100); }
    public int getSfxVolume() { return sfxVolume; }
    public void setSfxVolume(int value) { sfxVolume = clamp(value, 0, 100); }
    public int getNoteSpeed() { return noteSpeed; }
    public void setNoteSpeed(int value) { noteSpeed = clamp(value, 1, 10); }
    public int getDifficultyDisplayIndex() { return difficultyDisplayIndex; }
    public void setDifficultyDisplayIndex(int value) { difficultyDisplayIndex = clamp(value, 0, 2); }
    public boolean isHitEffects() { return hitEffects; }
    public void setHitEffects(boolean value) { hitEffects = value; }
    public int getResolutionIndex() { return resolutionIndex; }
    public void setResolutionIndex(int value) { resolutionIndex = clamp(value, 0, 2); }
    public boolean isFullscreen() { return fullscreen; }
    public void setFullscreen(boolean value) { fullscreen = value; }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
