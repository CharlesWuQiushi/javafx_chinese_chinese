package ui.components;

import java.util.ArrayList;
import java.util.List;

public sealed interface SessionCardAction {

    String text();
    default String styleClass() { return ""; }
    default boolean secondary() { return false; }


    record Join(String sessionId) implements SessionCardAction {
        @Override public String text() { return "加入"; }
        @Override public String styleClass() { return "accent"; }
    }

    record Decline(String sessionId) implements SessionCardAction {
        @Override public String text() { return "拒绝"; }
        @Override public boolean secondary() { return true; }
    }

    record Invite(String sessionId) implements SessionCardAction {
        @Override public String text() { return "邀请"; }
        @Override public String styleClass() { return "accent"; }
    }

    record Abandon(String sessionId) implements SessionCardAction {
        @Override public String text() { return "取消"; }
        @Override public String styleClass() { return "danger"; }
        @Override public boolean secondary() { return true; }
    }

    record Quit(String sessionId) implements SessionCardAction {
        @Override public String text() { return "退出"; }
        @Override public String styleClass() { return "danger"; }
        @Override public boolean secondary() { return true; }
    }

    record Ready(String sessionId, boolean currentlyReady) implements SessionCardAction {
        @Override public String text() { return currentlyReady ? "取消准备" : "准备"; }
        @Override public String styleClass() { return currentlyReady ? "" : "success"; }
    }

    record Continue(String sessionId) implements SessionCardAction {
        @Override public String text() { return "继续"; }
        @Override public String styleClass() { return "accent"; }
    }

    record Replay(String sessionId) implements SessionCardAction {
        @Override public String text() { return "回放"; }
    }

    record ViewDetails(String sessionId) implements SessionCardAction {
        @Override public String text() { return "详情"; }
        @Override public boolean secondary() { return true; }
    }

    static List<SessionCardAction> forModel(SessionCardModel model) {
        List<SessionCardAction> actions = new ArrayList<>();

        switch (model.phase()) {
            case HISTORY -> {}
            case ONGOING -> {
                actions.add(new Continue(model.sessionId()));
            }
            case PENDING_WAITING -> {
                actions.add(new Invite(model.sessionId()));
                actions.add(new Abandon(model.sessionId()));
            }
            case PENDING_JOINED -> {
                actions.add(new Ready(model.sessionId(), model.myReady()));
                // 创建者用 Abandon，加入者用 Quit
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
