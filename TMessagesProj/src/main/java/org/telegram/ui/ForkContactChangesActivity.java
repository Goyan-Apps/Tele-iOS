/*
 * This file is part of Tele iOS fork.
 */

package org.telegram.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.forkgram.ForkContactChangesStore;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;

/**
 * List of contacts whose changes (name / username / bio / phone / photo / blocked state)
 * were recorded by {@link ForkContactChangesStore}. Tapping a contact opens the
 * per-contact timeline ({@link ForkContactChangesDetailActivity}).
 */
public class ForkContactChangesActivity extends BaseFragment {

    private static final int MENU_CLEAR = 2;

    private RecyclerListView listView;
    private TextView emptyTextView;
    private ListAdapter adapter;
    private final ArrayList<ContactChangesEntry> contactEntries = new ArrayList<>();
    private final HashMap<String, Long> nameToUserIdCache = new HashMap<>();
    private final AvatarDrawable avatarDrawable = new AvatarDrawable();

    private static class ContactChangesEntry {
        final ArrayList<JSONObject> entries = new ArrayList<>();
        final LinkedHashSet<Long> userIds = new LinkedHashSet<>();
        final LinkedHashSet<String> usernames = new LinkedHashSet<>();
        String name = "?";
        TLRPC.User user;
    }

    private class ListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final Context context;

        public ListAdapter(Context context) {
            this.context = context;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder rawHolder, int position) {
            CellViewHolder holder = (CellViewHolder) rawHolder;
            ContactChangesEntry entry = contactEntries.get(position);

            holder.nameView.setText(entry.name);
            holder.countView.setText(LocaleController.formatString(R.string.ContactChangesCount, entry.entries.size()));

            TLRPC.User user = entry.user;
            if (user != null) {
                avatarDrawable.setInfo(currentAccount, user);
                holder.avatarView.setImage(ImageLocation.getForUserOrChat(user, ImageLocation.TYPE_SMALL), "50_50", avatarDrawable, user);
            } else {
                holder.avatarView.setImageDrawable(null);
            }
            holder.avatarView.setVisibility(user != null ? View.VISIBLE : View.INVISIBLE);
            holder.letterView.setBackground(createLetterBackground(entry.name));
            holder.letterView.setText(entry.name.length() > 0 ? entry.name.substring(0, 1).toUpperCase() : "?");
            holder.letterView.setVisibility(user != null ? View.INVISIBLE : View.VISIBLE);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout frameLayout = new FrameLayout(context);
            frameLayout.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(7), Theme.getColor(Theme.key_listSelectorSDK21, getResourceProvider())));

            BackupImageView avatarView = new BackupImageView(context);
            avatarView.setRoundRadius(AndroidUtilities.dp(22));
            frameLayout.addView(avatarView, LayoutHelper.createFrame(44, 44, Gravity.CENTER_VERTICAL | Gravity.LEFT, 16, 8, 0, 8));

            TextView letterView = new TextView(context);
            letterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            letterView.setTypeface(Typeface.DEFAULT_BOLD);
            letterView.setGravity(Gravity.CENTER);
            letterView.setTextColor(Color.WHITE);
            frameLayout.addView(letterView, LayoutHelper.createFrame(44, 44, Gravity.CENTER_VERTICAL | Gravity.LEFT, 16, 8, 0, 8));

            LinearLayout linearLayout = new LinearLayout(context);
            linearLayout.setOrientation(LinearLayout.VERTICAL);
            linearLayout.setGravity(Gravity.CENTER_VERTICAL);

            TextView nameView = new TextView(context);
            nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            nameView.setTypeface(AndroidUtilities.bold());
            nameView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
            nameView.setSingleLine(true);
            nameView.setEllipsize(TextUtils.TruncateAt.END);
            linearLayout.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 2));

            TextView countView = new TextView(context);
            countView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            countView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            countView.setSingleLine(true);
            linearLayout.addView(countView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 0));

            frameLayout.addView(linearLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.LEFT, 76, 10, 16, 10));

            View divider = new View(context);
            divider.setBackgroundColor(Theme.getColor(Theme.key_divider, getResourceProvider()));
            frameLayout.addView(divider, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 1, Gravity.BOTTOM | Gravity.LEFT, 76, 0, 0, 0));

            return new CellViewHolder(frameLayout, avatarView, letterView, nameView, countView);
        }

        @Override
        public int getItemCount() {
            return contactEntries.size();
        }
    }

    private static class CellViewHolder extends RecyclerView.ViewHolder {
        final BackupImageView avatarView;
        final TextView letterView;
        final TextView nameView;
        final TextView countView;

        public CellViewHolder(View itemView, BackupImageView avatarView, TextView letterView, TextView nameView, TextView countView) {
            super(itemView);
            this.avatarView = avatarView;
            this.letterView = letterView;
            this.nameView = nameView;
            this.countView = countView;
        }
    }

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) {
            return false;
        }
        loadEntries();
        return true;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(LocaleController.getString(R.string.ContactChangesTitle));
        actionBar.setCastShadows(false);
        actionBar.setAddToContainer(true);
        actionBar.createMenu().addItem(MENU_CLEAR, R.drawable.ic_ab_other);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_CLEAR) {
                    confirmClearAll();
                }
            }
        });

        FrameLayout frameLayout = new FrameLayout(context);
        fragmentView = frameLayout;

        emptyTextView = new TextView(context);
        emptyTextView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        emptyTextView.setGravity(Gravity.CENTER);
        emptyTextView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
        emptyTextView.setText(LocaleController.getString(R.string.ContactChangesEmpty));
        frameLayout.addView(emptyTextView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        emptyTextView.setPadding(0, AndroidUtilities.dp(150), 0, 0);

        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        adapter = new ListAdapter(context);
        listView.setAdapter(adapter);
        listView.setEmptyView(emptyTextView);
        listView.setOnItemClickListener(new RecyclerListView.OnItemClickListener() {
            @Override
            public void onItemClick(View view, int position) {
                if (position < 0 || position >= contactEntries.size()) {
                    return;
                }
                ContactChangesEntry entry = contactEntries.get(position);
                presentFragment(new ForkContactChangesDetailActivity(entry.userIds, entry.usernames, entry.name, entry.entries));
            }
        });
        listView.setOnItemLongClickListener(new RecyclerListView.OnItemLongClickListener() {
            @Override
            public boolean onItemClick(View view, int position) {
                if (position < 0 || position >= contactEntries.size()) {
                    return false;
                }
                confirmDeleteContact(contactEntries.get(position));
                return true;
            }
        });
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadEntries();
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void loadEntries() {
        contactEntries.clear();
        nameToUserIdCache.clear();
        ArrayList<JSONObject> allEntries = ForkContactChangesStore.getEntries();
        for (int a = 0; a < allEntries.size(); a++) {
            JSONObject entry = allEntries.get(a);
            if (entry == null) {
                continue;
            }
            findOrCreateAggregate(entry).entries.add(entry);
        }
        for (int a = 0; a < contactEntries.size(); a++) {
            updateAggregate(contactEntries.get(a));
        }
    }

    private ContactChangesEntry findOrCreateAggregate(JSONObject entry) {
        long userId = entry.optLong("uid", 0);
        String storedName = entry.optString("name", "");
        String storedUsername = entry.optString("uname", "");

        if (userId <= 0) {
            userId = resolveUserIdForName(storedName.length() > 0 ? storedName : storedUsername);
            if (userId > 0) {
                try {
                    entry.put("uid", userId);
                } catch (Throwable ignore) {
                }
            }
        }

        ContactChangesEntry aggregate = null;
        if (userId > 0) {
            for (int a = 0; a < contactEntries.size(); a++) {
                if (contactEntries.get(a).userIds.contains(userId)) {
                    aggregate = contactEntries.get(a);
                    break;
                }
            }
        }
        if (aggregate == null && storedUsername.length() > 0) {
            for (int a = 0; a < contactEntries.size(); a++) {
                if (contactEntries.get(a).usernames.contains(storedUsername)) {
                    aggregate = contactEntries.get(a);
                    break;
                }
            }
        }
        if (aggregate == null && userId <= 0 && storedName.length() > 0) {
            for (int a = 0; a < contactEntries.size(); a++) {
                if (contactEntries.get(a).name.equals(storedName)) {
                    aggregate = contactEntries.get(a);
                    break;
                }
            }
        }
        if (aggregate == null) {
            aggregate = new ContactChangesEntry();
            contactEntries.add(aggregate);
        }
        if (userId > 0) {
            aggregate.userIds.add(userId);
        }
        if (storedUsername.length() > 0) {
            aggregate.usernames.add(storedUsername);
        }
        return aggregate;
    }

    private long resolveUserIdForName(String name) {
        if (name == null || name.length() == 0 || "?".equals(name)) {
            return 0;
        }
        Long cached = nameToUserIdCache.get(name);
        if (cached != null) {
            return cached;
        }
        long userId = ForkContactChangesStore.findUserIdForName(name);
        nameToUserIdCache.put(name, userId);
        return userId;
    }

    private void updateAggregate(ContactChangesEntry aggregate) {
        aggregate.user = resolveUser(aggregate);
        if (aggregate.user != null) {
            String name = UserObject.getUserName(aggregate.user);
            aggregate.name = name != null && name.length() > 0 ? name : ForkContactChangesStore.getDisplayName(aggregate.user);
        } else if (!aggregate.usernames.isEmpty() && ("?".equals(aggregate.name) || aggregate.name.length() == 0)) {
            aggregate.name = "@" + aggregate.usernames.iterator().next();
        } else if (aggregate.name == null || aggregate.name.length() == 0) {
            aggregate.name = "?";
        }
    }

    private TLRPC.User resolveUser(ContactChangesEntry aggregate) {
        TLRPC.User user = ForkContactChangesStore.findUserByUserIds(aggregate.userIds);
        if (user != null) {
            return user;
        }
        for (String username : aggregate.usernames) {
            user = ForkContactChangesStore.findUserByName(username);
            if (user != null) {
                return user;
            }
        }
        if (aggregate.name != null && aggregate.name.length() > 0 && !"?".equals(aggregate.name)) {
            user = ForkContactChangesStore.findUserByName(aggregate.name);
        }
        return user;
    }

    private GradientDrawable createLetterBackground(String name) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(ForkContactChangesStore.getAvatarColor(name));
        return drawable;
    }

    private void confirmClearAll() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.ContactChangesTitle));
        builder.setMessage(LocaleController.getString(R.string.ContactChangesClearConfirm));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.ContactChangesClear), new AlertDialog.OnButtonClickListener() {
            @Override
            public void onClick(AlertDialog dialog, int which) {
                ForkContactChangesStore.clear();
                loadEntries();
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
            }
        });
        showDialog(builder.create());
    }

    private void confirmDeleteContact(final ContactChangesEntry aggregate) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(LocaleController.formatString(R.string.ContactChangesDeleteContact, aggregate.name));
        builder.setMessage(LocaleController.getString(R.string.ContactChangesDeleteContactConfirm));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.ContactChangesDelete), new AlertDialog.OnButtonClickListener() {
            @Override
            public void onClick(AlertDialog dialog, int which) {
                ForkContactChangesStore.deleteEntriesFor(aggregate.userIds, aggregate.usernames);
                loadEntries();
                if (adapter != null) {
                    adapter.notifyDataSetChanged();
                }
            }
        });
        showDialog(builder.create());
    }
}
