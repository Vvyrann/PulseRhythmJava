package game;

import java.util.EnumMap;
import java.util.Map;

public class ScoreManager {
    private final Map<Judgement, Integer> counts = new EnumMap<>(Judgement.class);

    private long score;
    private int combo;
    private int maxCombo;
    private double weightSum;
    private int judgeCount;

    // reset the score when you restart
    public ScoreManager(){reset();}
    public void reset(){
        this.score = 0;
        this.combo = 0;
        this.maxCombo = 0;
        this.weightSum = 0;
        this.judgeCount = 0;
        counts.clear();
        for(Judgement j : Judgement.values()){
            counts.put(j, 0);
        }
    }

    public void record(Judgement j){
        if(j == null){return;}
        counts.put(j, counts.get(j) + 1);
        judgeCount++;
        weightSum += j.weight;

        if(j == Judgement.MISS){
            combo = 0;
        }else{
            combo++;
            if(combo > maxCombo){
                maxCombo = combo;
            }

            // scale the points by accuracy
            long basePoints = Math.round(j.weight * 1000.0);
            long comboBonus = Math.min(combo, 50) * 10L;
            score += basePoints + comboBonus;
        }
    }

    public long getScore(){
        return score;
    }

    public int getCombo(){
        return combo;
    }

    public int getMaxCombo(){
        return maxCombo;
    }

    public int getCount(Judgement j){
        return counts.getOrDefault(j, 0);
    }

    public double getAccuracyPercent(){
        if(judgeCount == 0){
            return 100;
        }else{
            return (weightSum/judgeCount) * 100.0;
        }
    }

    // using this for hold handling
    public void breakCombo(){
        combo = 0;
    }
}
