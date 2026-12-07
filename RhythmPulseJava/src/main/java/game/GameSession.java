package game;

import input.InputManager;

// when the game is running
public class GameSession {
    private final Beatmap beatmap;
    private final InputManager inputM;
    private final ScoreManager scoreM;

    private boolean running;
    private boolean paused;

    public GameSession(Beatmap beatmap){
        if(beatmap == null){
            throw new IllegalAccessException("Beatmap cannot be null");
        }
        this.beatmap = beatmap;
        this.inputM = new InputManager();
        this.scoreM = new ScoreManager();

        this.running = false;
        this.paused = false;
    }

    public void start(){
        // first reset the note and the manager
        for(Note note : beatmap.getNotes()){
            note.resetRuntime();
        }
        scoreM.reset();
        inputM.reset();

        startTime = System.nanoTime();
        pausedTime = 0;

        running = true;
        paused = false;
    }
    
    public void pause(){
        if(running && !paused){
            pausedTime = getSongTimeMs();
            paused = true;
        }
    }

    public void resume(){
        if(running && paused){
            startTime = System.nanoTime() - (pausedTime * 1_000_000);
            paused = false;
        }
    }

    public Beatmap getBeatmap(){
        return beatmap;
    }

    public InputManager getInputManager(){
        return inputManager;
    }

    public ScoreManager getScoreManager(){
        return scoreManager;
    }

    public boolean isRunning(){
        return running;
    }

    public boolean isPaused(){
        return paused;
    }

    // setting up for song duration
    private long startTime;
    private long pausedTime;

    public long getSongTimeMs(){
        if(!running){
            return 0;
        }
        if(paused){
            return pausedTime;
        }
        // duration = current - start, also converting it into ms
        return (System.nanoTime() - startTime) / 1_000_000;
    }

    public boolean isActive(){
        return running && !paused;
    }

    public void stop(){
        running = false;
        paused = false;
        pausedTime = 0;
        inputM.reset();
    }

    // work in progress ---
}
