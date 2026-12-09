package models;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SongGroup {
    private final List<Song> songs = new ArrayList<>();

    public void add(Song song) {
        if (song != null) songs.add(song);
    }

    public List<Song> getSongs() {
        return Collections.unmodifiableList(songs);
    }
}
