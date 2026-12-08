package ui.screens;

/** A full-window screen managed by app.Application's card layout. */
public interface Screen {
    /** Called on the EDT every time the screen becomes the visible one (rebuild/refresh here). */
    default void onShow() {}
    /** Called on the EDT when another screen replaces this one. */
    default void onHide() {}
}
