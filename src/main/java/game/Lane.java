package game;

import java.util.*;

public class Lane {
    public record laneColor(String name, String color, int r, int g, int b) {};

    // following FNF color scheme
    public static laneColor[] colors = {
        new LaneColor("purple", "#C24B99", 194, 75, 153),
        new LaneColor("blue", "#00FFFF", 0, 255, 255),
        new LaneColor("green", "#12FA05", 18, 250, 5),
        new LaneColor("red", "#F9393F", 249, 57, 63)
    };

    public final int index;
    public laneColor color;
    public double pressGlow;
    public boolean press;

    // pressing
    public Lanes(int index){
        this.index = index;
        this.color = colors[index % colors.length];
    }

    public void press(){
        press = true;
        pressGlow = 1;
    }

    public void release(){
        press = false;
    }

    public void update(double decay_time){
        if(pressGlow > 0){
            double decay = press ? 2.2 : 5.5;
            pressGlow = Math.max(0, pressGlow - decay * decay_time);
        }
    }
}
