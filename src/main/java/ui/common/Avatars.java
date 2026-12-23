package ui.common;

import dao.UserDao;

import javax.imageio.ImageIO;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Profile pictures: preparing an uploaded file, and a memory cache shared by every {@link AvatarView}.
 * Photos are loaded from the database in the background, once per user; a view that is waiting for its
 * photo shows the initials and is repainted when the photo arrives.
 */
public final class Avatars {
    /** Side of the stored square photo, in pixels (large enough for the 96 px view on a Retina screen). */
    public static final int STORED_SIZE = 256;
    /** Biggest file accepted for upload. */
    public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    private static final UserDao DAO = new UserDao();
    private static final Map<Integer, BufferedImage> PHOTOS = new HashMap<>();   // only users with a photo
    private static final Set<Integer> KNOWN = new java.util.HashSet<>();          // looked up already (photo or not)
    private static final Set<Integer> LOADING = new java.util.HashSet<>();
    private static final Set<Component> VIEWS = Collections.newSetFromMap(new WeakHashMap<>());

    private Avatars() {}

    /** The photo if it is already in memory, else null (the caller shows initials). */
    public static BufferedImage get(int userId) { return PHOTOS.get(userId); }

    /** Loads the photos of these users if not known yet, then repaints the views and calls {@code done}. */
    public static void load(Collection<Integer> userIds, Runnable done) {
        List<Integer> missing = new ArrayList<>();
        for (Integer id : userIds) if (id != null && !KNOWN.contains(id) && !LOADING.contains(id)) missing.add(id);
        if (missing.isEmpty()) {
            if (done != null) done.run();
            return;
        }
        LOADING.addAll(missing);
        new SwingWorker<Map<Integer, byte[]>, Void>() {
            @Override protected Map<Integer, byte[]> doInBackground() throws Exception { return DAO.avatars(missing); }
            @Override protected void done() {
                LOADING.removeAll(missing);
                try {
                    for (Map.Entry<Integer, byte[]> e : get().entrySet()) {
                        BufferedImage img = decode(e.getValue());
                        if (img != null) PHOTOS.put(e.getKey(), img);
                    }
                    KNOWN.addAll(missing);
                } catch (Exception ex) {
                    System.err.println("Photos not loaded: " + ex.getMessage());
                }
                repaintViews();
                if (done != null) done.run();
            }
        }.execute();
    }

    /** After the user changed or removed their photo (img null): updates every view on screen. */
    public static void replace(int userId, BufferedImage img) {
        if (img == null) PHOTOS.remove(userId); else PHOTOS.put(userId, img);
        KNOWN.add(userId);
        repaintViews();
    }

    static void register(Component view) { VIEWS.add(view); }

    private static void repaintViews() {
        for (Component c : new ArrayList<>(VIEWS)) c.repaint();
    }

    // =====================================================================
    // Preparing an uploaded picture
    // =====================================================================
    /**
     * Reads an image file (PNG, JPEG, GIF, BMP), keeps the centred square, resizes it to 256 x 256 and
     * returns it as PNG bytes. Throws IOException with a French message the screen can show.
     */
    public static byte[] prepare(File file) throws IOException {
        if (file.length() > MAX_FILE_BYTES) throw new IOException(I18n.t("L'image dépasse 10 Mo. Choisissez une image plus légère."));
        BufferedImage src = ImageIO.read(file);
        if (src == null) throw new IOException(I18n.t("Ce fichier n'est pas une image lisible (PNG, JPEG, GIF ou BMP)."));
        int side = Math.min(src.getWidth(), src.getHeight());
        BufferedImage square = src.getSubimage((src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);

        // shrink in halves first: one big jump to 256 px would look grainy
        BufferedImage img = square;
        int size = side;
        while (size / 2 >= STORED_SIZE) {
            size /= 2;
            img = scale(img, size);
        }
        img = scale(img, STORED_SIZE);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    public static BufferedImage decode(byte[] png) {
        if (png == null) return null;
        try {
            return ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException e) {
            return null;
        }
    }

    private static BufferedImage scale(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();
        return out;
    }
}
