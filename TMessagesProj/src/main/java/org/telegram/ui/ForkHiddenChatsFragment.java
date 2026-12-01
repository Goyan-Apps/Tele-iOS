package org.telegram.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.forkgram.HiddenChatsHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

// Tele iOS: list of hidden chats with type filter chips (b78 fork feature).
public class ForkHiddenChatsFragment extends BaseFragment {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_USERS = 1;
    private static final int FILTER_GROUPS = 2;
    private static final int FILTER_CHANNELS = 3;
    private static final int FILTER_BOTS = 4;

    private RecyclerListView listView;
    private ListAdapter adapter;
    private LinearLayout chipsRow;
    private final List<Integer> chipViews = new ArrayList<>();
    private int currentFilter = FILTER_ALL;
    private int chipSelected;

    private final List<Long> visibleIds = new ArrayList<>();

    private static class Item {
        long dialogId;
        CharSequence title;
        boolean isUser;
        boolean isGroup;
        boolean isChannel;
        boolean isBot;
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {

        private final Context context;

        public ListAdapter(Context ctx) {
            context = ctx;
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int p = holder.getAdapterPosition();
            return p >= 0 && p < visibleIds.size();
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            TextCell cell = new TextCell(context);
            cell.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            return new RecyclerListView.Holder(cell);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            Item item = itemFor(position);
            TextCell cell = (TextCell) holder.itemView;
            if (item == null) {
                cell.setText("", false);
                return;
            }
            int icon = item.isUser ? R.drawable.menu_profile_colors : (item.isChannel ? R.drawable.msg_channel : (item.isBot ? R.drawable.msg_bot : R.drawable.msg_groups));
            cell.setTextAndIcon(item.title, icon, position != visibleIds.size() - 1);
        }

        @Override
        public int getItemCount() {
            return visibleIds.size();
        }
    }

    private Item itemFor(int position) {
        if (position < 0 || position >= visibleIds.size()) {
            return null;
        }
        long did = visibleIds.get(position);
        TLRPC.Dialog dialog = MessagesController.getInstance(currentAccount).dialogs_dict.get(did);
        Item item = new Item();
        item.dialogId = did;
        if (dialog == null) {
            item.title = LocaleController.getString(R.string.ForkgramUnknownChat);
            return item;
        }
        if (dialog instanceof TLRPC.TL_dialogFolder) {
            return null;
        }
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(MessageObjectPeerId(dialog.id));
        TLRPC.Chat chat = user == null ? MessagesController.getInstance(currentAccount).getChat(-(int) dialog.id) : null;
        if (user != null) {
            item.title = UserObject.getUserName(user);
            item.isUser = true;
            item.isBot = user.bot;
        } else if (chat != null) {
            item.title = chat.title;
            item.isChannel = chat.broadcast;
            item.isGroup = !chat.broadcast;
        } else {
            item.title = LocaleController.getString(R.string.ForkgramUnknownChat);
        }
        return item;
    }

    private int MessageObjectPeerId(long dialogId) {
        return (int) dialogId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.ForkgramHiddenChats));
        actionBar.setAllowOverlayTitle(true);
        actionBar.setCastShadows(true);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.VERTICAL);
        root.addView(top, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        HorizontalScrollView chips = new HorizontalScrollView(context);
        chips.setHorizontalScrollBarEnabled(false);
        chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        chips.addView(chipsRow, new HorizontalScrollView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        top.addView(chips, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        buildChips(context);

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setAdapter(adapter = new ListAdapter(context));
        listView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        listView.setOnItemClickListener((view, position) -> {
            Item item = itemFor(position);
            if (item != null) {
                openChat(item);
            }
        });
        listView.setOnItemLongClickListener((view, position) -> {
            Item item = itemFor(position);
            if (item != null) {
                confirmUnhide(item);
                return true;
            }
            return false;
        });
        top.addView(listView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        fragmentView = root;
        reload();
        return fragmentView;
    }

    private void buildChips(Context context) {
        chipViews.clear();
        chipsRow.removeAllViews();
        String[] names = {
            LocaleController.getString(R.string.ForkgramFilterAll),
            LocaleController.getString(R.string.ForkgramFilterUsers),
            LocaleController.getString(R.string.ForkgramFilterGroups),
            LocaleController.getString(R.string.ForkgramFilterChannels),
            LocaleController.getString(R.string.ForkgramFilterBots)
        };
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView chip = new TextView(context);
            chip.setTextSize(14);
            chip.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(8), AndroidUtilities.dp(16), AndroidUtilities.dp(8));
            chip.setBackgroundDrawable(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(18), 0, 0x14000000));
            chip.setOnClickListener(v -> {
                currentFilter = index;
                reload();
            });
            chipsRow.addView(chip);
            chipViews.add(i);
        }
        styleChips();
    }

    private void styleChips() {
        String[] names = {
            LocaleController.getString(R.string.ForkgramFilterAll),
            LocaleController.getString(R.string.ForkgramFilterUsers),
            LocaleController.getString(R.string.ForkgramFilterGroups),
            LocaleController.getString(R.string.ForkgramFilterChannels),
            LocaleController.getString(R.string.ForkgramFilterBots)
        };
        for (int i = 0; i < chipsRow.getChildCount(); i++) {
            TextView chip = (TextView) chipsRow.getChildAt(i);
            chip.setText(names[i]);
            boolean selected = i == currentFilter;
            chip.setTextColor(Theme.getColor(selected ? Theme.key_windowBackgroundWhiteBlueText2 : Theme.key_windowBackgroundWhiteBlackText));
            chip.setTypeface(selected ? AndroidUtilities.bold() : Typeface.DEFAULT);
        }
    }

    private boolean matchesFilter(Item item) {
        switch (currentFilter) {
            case FILTER_USERS:
                return item.isUser && !item.isBot;
            case FILTER_GROUPS:
                return item.isGroup;
            case FILTER_CHANNELS:
                return item.isChannel;
            case FILTER_BOTS:
                return item.isBot;
            default:
                return true;
        }
    }

    private void reload() {
        visibleIds.clear();
        Set<Long> hidden = HiddenChatsHelper.getHiddenIds(currentAccount);
        ArrayList<Long> sorted = new ArrayList<>(hidden);
        Collections.sort(sorted, Comparator.reverseOrder());
        for (long did : sorted) {
            Item item = itemForById(did);
            if (item != null && matchesFilter(item)) {
                visibleIds.add(did);
            }
        }
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        styleChips();
    }

    private Item itemForById(long did) {
        Item item = new Item();
        item.dialogId = did;
        TLRPC.Dialog dialog = MessagesController.getInstance(currentAccount).dialogs_dict.get(did);
        if (dialog == null || dialog instanceof TLRPC.TL_dialogFolder) {
            return null;
        }
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser((int) dialog.id);
        TLRPC.Chat chat = user == null ? MessagesController.getInstance(currentAccount).getChat((int) -dialog.id) : null;
        if (user != null) {
            item.title = UserObject.getUserName(user);
            item.isUser = true;
            item.isBot = user.bot;
        } else if (chat != null) {
            item.title = chat.title;
            item.isChannel = chat.broadcast;
            item.isGroup = !chat.broadcast;
        } else {
            item.title = LocaleController.getString(R.string.ForkgramUnknownChat);
        }
        return item;
    }

    private void openChat(Item item) {
        android.os.Bundle args = new android.os.Bundle();
        if (item.dialogId > 0) {
            args.putInt("user_id", (int) item.dialogId);
        } else {
            args.putInt("chat_id", (int) -item.dialogId);
        }
        presentFragment(new ChatActivity(args), true);
    }

    private void confirmUnhide(Item item) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(item.title);
        builder.setMessage(LocaleController.getString(R.string.ForkgramUnhide));
        builder.setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
            Set<Long> hidden = new HashSet<>(HiddenChatsHelper.getHiddenIds(currentAccount));
            hidden.remove(item.dialogId);
            HiddenChatsHelper.setHiddenIds(currentAccount, hidden);
            reload();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        // nothing to clean up
    }
}
