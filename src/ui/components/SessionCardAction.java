package ui.components;

import java.util.ArrayList;
import java.util.List;

/**
 * SessionCard 动作定义
 * 
 * <p>描述一个可点击的操作按钮，包括文本、样式、回调。
 * 使用 sealed interface + record 实现类型安全的动作类型。
 */
public sealed interface SessionCardAction {

    /** 动作显示文本 */
    String text();

    /** 按钮样式类（如 "accent", "danger", "success" 等） */
    default String styleClass() { return ""; }

    /** 是否为次要操作（显示更小/更淡） */
    default boolean secondary() { return false; }

    // ==================== 预定义动作类型 ====================

    /** 加入对局（接受邀请） */
    record Join(String sessionId) implements SessionCardAction {
        @Override public String text() { return "加入"; }
        @Override public String styleClass() { return "accent"; }
    }

    /** 拒绝邀请 */
    record Decline(String sessionId) implements SessionCardAction {
        @Override public String text() { return "拒绝"; }
        @Override public boolean secondary() { return true; }
    }

    /** 发送邀请 */
    record Invite(String sessionId) implements SessionCardAction {
        @Override public String text() { return "邀请"; }
        @Override public String styleClass() { return "accent"; }
    }

    /** 取消/放弃对局（创建者使用） */
    record Abandon(String sessionId) implements SessionCardAction {
        @Override public String text() { return "取消"; }
        @Override public String styleClass() { return "danger"; }
        @Override public boolean secondary() { return true; }
    }

    /** 退出对局（加入者使用） */
    record Quit(String sessionId) implements SessionCardAction {
        @Override public String text() { return "退出"; }
        @Override public String styleClass() { return "danger"; }
        @Override public boolean secondary() { return true; }
    }

    /** 准备/取消准备 */
    record Ready(String sessionId, boolean currentlyReady) implements SessionCardAction {
        @Override public String text() { return currentlyReady ? "取消准备" : "准备"; }
        @Override public String styleClass() { return currentlyReady ? "" : "success"; }
    }

    /** 继续对局 */
    record Continue(String sessionId) implements SessionCardAction {
        @Override public String text() { return "继续"; }
        @Override public String styleClass() { return "accent"; }
    }

    /** 回放历史对局 */
    record Replay(String sessionId) implements SessionCardAction {
        @Override public String text() { return "回放"; }
    }

    /** 查看详情 */
    record ViewDetails(String sessionId) implements SessionCardAction {
        @Override public String text() { return "详情"; }
        @Override public boolean secondary() { return true; }
    }

    // ==================== 工厂方法 ====================

    /**
     * 根据 Card Model 生成可用动作列表
     */
    static List<SessionCardAction> forModel(SessionCardModel model) {
        List<SessionCardAction> actions = new ArrayList<>();

        switch (model.phase()) {
            case HISTORY -> {
                actions.add(new Replay(model.sessionId()));
                actions.add(new ViewDetails(model.sessionId()));
            }
            case ONGOING -> {
                actions.add(new Continue(model.sessionId()));
            }
            case PENDING_WAITING -> {
                actions.add(new Invite(model.sessionId()));
                actions.add(new Abandon(model.sessionId()));
            }
            case PENDING_JOINED -> {
                actions.add(new Ready(model.sessionId(), model.myReady()));
                // 创建者使用 Abandon，加入者使用 Quit
                if (model.isCreator()) {
                    actions.add(new Abandon(model.sessionId()));
                } else {
                    actions.add(new Quit(model.sessionId()));
                }
            }
            case INVITATION -> {
                actions.add(new Join(model.sessionId()));
                actions.add(new Decline(model.sessionId()));
            }
        }

        return actions;
    }
}
