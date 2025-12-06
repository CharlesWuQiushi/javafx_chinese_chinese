package ui;

import javafx.scene.image.Image;
import javafx.scene.media.Media;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 资源管理器 - 管理游戏图片和音频资源
 * 
 * 使用单例模式，线程安全的 ConcurrentHashMap 存储资源
 */
public class ResourcesManager {
    private ResourcesManager() {
        loadResources();
    }

    /**
     * 加载所有资源
     */
    public void loadResources() {
        imgPool.clear();
        mediaPool.clear();

        // 黑方棋子图片
        imgPool.put(ResID.bE, new Image("/img/qizi/E.png"));
        imgPool.put(ResID.bD, new Image("/img/qizi/D.png"));
        imgPool.put(ResID.bC, new Image("/img/qizi/C.png"));
        imgPool.put(ResID.bB, new Image("/img/qizi/B.png"));
        imgPool.put(ResID.bA, new Image("/img/qizi/A.png"));
        imgPool.put(ResID.bG, new Image("/img/qizi/G.png"));
        imgPool.put(ResID.bF, new Image("/img/qizi/F.png"));

        // 红方棋子图片
        imgPool.put(ResID.rE, new Image("/img/qizi/ee.png"));
        imgPool.put(ResID.rD, new Image("/img/qizi/dd.png"));
        imgPool.put(ResID.rC, new Image("/img/qizi/cc.png"));
        imgPool.put(ResID.rB, new Image("/img/qizi/bb.png"));
        imgPool.put(ResID.rA, new Image("/img/qizi/aa.png"));
        imgPool.put(ResID.rG, new Image("/img/qizi/gg.png"));
        imgPool.put(ResID.rF, new Image("/img/qizi/ff.png"));

        // 音效资源（如需启用，取消注释并提供音频文件）
        // mediaPool.put(ResID.MOVE_SOUND, new Media(getClass().getResource("/audio/move.mp3").toExternalForm()));
        // mediaPool.put(ResID.CAPTURE_SOUND, new Media(getClass().getResource("/audio/capture.mp3").toExternalForm()));
        // mediaPool.put(ResID.CHECK_SOUND, new Media(getClass().getResource("/audio/check.mp3").toExternalForm()));
    }

    /**
     * 获取图片资源
     */
    public Image getImage(ResID id) {
        return imgPool.get(id);
    }

    /**
     * 获取媒体资源
     */
    public Media getMedia(ResID id) {
        return mediaPool.get(id);
    }

    /**
     * 获取单例实例
     */
    public static ResourcesManager getInstance() {
        return INSTANCE;
    }

    private static final ResourcesManager INSTANCE = new ResourcesManager();
    private final ConcurrentHashMap<ResID, Image> imgPool = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<ResID, Media> mediaPool = new ConcurrentHashMap<>();
}
