package ui.common;


public final class Assets {
    private Assets() {}

    /** The university's logo (the administrator's, or the shipped one) at size x size, without background. */
    public static javax.swing.Icon logo(int size) {
        return Brand.logo(size);
    }
}
