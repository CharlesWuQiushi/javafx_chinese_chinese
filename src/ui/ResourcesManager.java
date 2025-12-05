package ui;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.media.Media;
import java.io.File;
import java.util.concurrent.ConcurrentHashMap;
import core.*;

public class ResourcesManager {
    private ResourcesManager() {
        load_resources();
    }

    public void load_resources() {
        img_pool.clear();
        media_pool.clear();

        img_pool.put(ResID.bE, new Image("/img/qizi/E.png"));
        img_pool.put(ResID.bD, new Image("/img/qizi/D.png"));
        img_pool.put(ResID.bC, new Image("/img/qizi/C.png"));
        img_pool.put(ResID.bB, new Image("/img/qizi/B.png"));
        img_pool.put(ResID.bA, new Image("/img/qizi/A.png"));
        img_pool.put(ResID.bG, new Image("/img/qizi/G.png"));
        img_pool.put(ResID.bF, new Image("/img/qizi/F.png"));
        img_pool.put(ResID.rE, new Image("/img/qizi/ee.png"));
        img_pool.put(ResID.rD, new Image("/img/qizi/dd.png"));
        img_pool.put(ResID.rC, new Image("/img/qizi/cc.png"));
        img_pool.put(ResID.rB, new Image("/img/qizi/bb.png"));
        img_pool.put(ResID.rA, new Image("/img/qizi/aa.png"));
        img_pool.put(ResID.rG, new Image("/img/qizi/gg.png"));
        img_pool.put(ResID.rF, new Image("/img/qizi/ff.png"));

    }

    public Image get_image(ResID id)
    {
        return img_pool.get(id);
    }

    public Media get_media(ResID id)
    {
        return media_pool.get(id);
    }

    public static ResourcesManager getInstance()
    {
        return instance;
    }

    private static final ResourcesManager instance = new ResourcesManager();
    private ConcurrentHashMap<ResID, Image> img_pool = new ConcurrentHashMap<>();
    private ConcurrentHashMap<ResID, Media> media_pool = new ConcurrentHashMap<>();

}
