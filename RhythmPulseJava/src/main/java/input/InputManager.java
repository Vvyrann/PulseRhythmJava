package input;

import java.awt.event.KeyEvent;

public class InputManager {

    // set default key to D, F, J, K
    private int[] laneKey = {
        KeyEvent.VK_D,
        KeyEvent.VK_F,
        KeyEvent.VK_J,
        KeyEvent.VK_K
    };

    private boolean[] pressed = new boolean[4];
    private boolean[] justPressed = new boolean[4];

    public void keyPressed(int keyCode){
        for(int i = 0; i < laneKey.length; i++){
            if(keyCode == laneKey[i] && !pressed[i]){
                pressed[i] = true;
                justPressed[i] = true;
            }
        }
    }

    public void keyReleased(int keyCode){
        for(int i = 0; i < laneKey.length; i++){
            if(keyCode == laneKey[i]){
                pressed[i] = false;
            }
        }
    }

    public boolean isPressed(int lane){
        return pressed[lane];
    }

    public void setLaneKey(int lane, int keyCode){
        if(lane < 0 || lane >= laneKey.length){
            throw new IllegalArgumentException("Invalid lane");
        }
        laneKey[lane] = keyCode;
    }

    // this returns true for new pressed key only once
    // this prevents the hold key from repeatedly triggering tap notes
    public boolean consumeJustPressed(int lane){
        if(lane < 0 || lane >= justPressed.length){
            return false;
        }

        boolean result = justPressed[lane];
        justPressed[lane] = false;
        return result;
    }

    public void reset(){
        for(int i = 0; i < laneKey.length; i++){
            Pressed[i] = false;
            justPressed[i] = false;
        }
    }

    // get which lane
    public int getLaneForKey(int keyCode){
        for(int i = 0; i < laneKey.length; i++){
            if(laneKey[i] == keyCode){
                return i;
            }
        }
        return -1;
    }
}
