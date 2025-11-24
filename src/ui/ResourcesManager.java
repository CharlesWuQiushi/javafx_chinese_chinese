package ui;

import javafx.scene.image.Image;
import javafx.scene.media.Media;

import java.io.File;
import java.util.concurrent.ConcurrentHashMap;

public class ResourcesManager
{


    private ResourcesManager()
    {
        load_resources();
    }

    public void load_resources()
    {
        img_pool.put(ResID.Img_Background, new Image("/img/chessboard.png"));
        img_pool.put(ResID.Img_toolbar, new Image("/img/toolbar.jpg"));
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
        img_pool.put(ResID.selected_frame, new Image("/img/selected.png"));
        img_pool.put(ResID.reachable_frame, new Image("/img/reachable.png"));
        img_pool.put(ResID.tool_btn_restart, new Image("/img/tool_btn_restart.png"));
        img_pool.put(ResID.tool_btn_retry, new Image("/img/tool_btn_retry.png"));
        img_pool.put(ResID.tool_btn_exit, new Image("/img/tool_btn_exit.png"));
        img_pool.put(ResID.icon, new Image("/img/icon.png"));
        img_pool.put(ResID.main_icon, new Image("/img/main_icon.png"));

//        media_pool.put(ResID.sound_piece_move, new Media(new File(new File("resources\\voice\\move.mp3").getAbsolutePath()).toURI().toString()));
//        media_pool.put(ResID.sound_win, new Media(new File(new File("resources\\voice\\win.mp3").getAbsolutePath()).toURI().toString()));
//        media_pool.put(ResID.sound_lose, new Media(new File(new File("resources\\voice\\lose.mp3").getAbsolutePath()).toURI().toString()));
//        media_pool.put(ResID.sound_bgm, new Media(new File(new File("resources\\voice\\bgm.mp3").getAbsolutePath()).toURI().toString()));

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
