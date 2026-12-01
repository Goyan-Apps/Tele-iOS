package org.telegram.messenger.forkgram;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

// Tele iOS: fake verified badge. A purely cosmetic, display-only toggle stored in the
// global main settings ("fork_verified"). When enabled, the blue verified tick is drawn
// next to the user/chat name in the profile, the chat header and the chat list, even if
// the server never verified that peer. It never changes any server state and never
// touches the TLRPC objects' verified fields.
public class ForkVerified {

    public static boolean isEnabled() {
        try {
            return MessagesController.getGlobalMainSettings().getBoolean("fork_verified", false);
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isUserVerified(long userId) {
        return isEnabled() ? true : serverUserVerified(userId);
    }

    public static boolean isChatVerified(long chatId) {
        return isEnabled() ? true : serverChatVerified(chatId);
    }

    private static boolean serverUserVerified(long userId) {
        if (userId == 0) {
            return false;
        }
        try {
            TLRPC.User user = MessagesController.getInstance(UserConfig.selectedAccount).getUser(userId);
            return user != null && user.verified;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean serverChatVerified(long chatId) {
        if (chatId == 0) {
            return false;
        }
        try {
            TLRPC.Chat chat = MessagesController.getInstance(UserConfig.selectedAccount).getChat(chatId);
            return chat != null && chat.verified;
        } catch (Exception e) {
            return false;
        }
    }
}
