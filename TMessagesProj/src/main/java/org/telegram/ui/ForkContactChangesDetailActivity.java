/*
 * This file is part of Tele iOS fork.
 */

package org.telegram.ui;

import android.content.Context;
import android.content.DialogInterface;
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
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.forkgram.ForkContactChangesStore;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;

/**
 * Timeline of the recorded changes of one contact, with a filter bottom sheet
 * (All / Photo / Photo remove / Phone / Name / Username / Bio / Blocked / Unblocked).
 * The selected filter is persisted under "fork_contact_changes" → "detail_filter".
 */
public class ForkContactChangesDetailActivity extends BaseFragment {

    private static final int MENU_FILTER = 1;
    private static final int MENU_DELETE = 2;

    private final LinkedHashSet<Long> userIds;
    private final LinkedHashSet<String> usernames;
    private final String contactName;
    private final ArrayList<JSONObject> passedEntries;
    private final AvatarDrawable avatarDrawable = new AvatarDrawable();

    private RecyclerListView listView;
    private TextView emptyTextView;
    private ListAdapter adapter;
    private LinearLayout headerView;
    private TextView headerCountView;
    private TextView headerLetterView;
    private BackupImageView headerAvatarView;
    private TLRPC.User user;
    private final ArrayList<JSONObject> allEntries = new ArrayList<>();
    private final ArrayList<JSONObject> visibleEntries = new ArrayList<>();
    private int filterIndex = 0;

    public ForkContactChangesDetailActivity(Collection<Long> userIds, Collection<String> usernames, String contactName, ArrayList<JSONObject> entries) {
        this.userIds = userIds != null ? new LinkedHashSet<>(userIds) : new LinkedHashSet<>();
        this.usernames = usernames != null ? new LinkedHashSet<>(usernames) : new LinkedHashSet<>();
        if (this.usernames.isEmpty() && contactName != null && contactName.length() > 0) {
            this.usernames.add(contactName);
        }
        this.contactName = contactName != null && contactName.length() > 0 ? contactName : "?";
        this.passedEntries = entries;
    }

    private class ListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final Context context;

        public ListAdapter(Context context) {
            this.context = context;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder rawHolder, int position) {
            if (position == 0) {
                setupHeader();
                updateHeaderCount();
                return;
            }
            JSONObject entry = visibleEntries.get(position - 1);
            ((EntryRow) ((CellViewHolder) rawHolder).itemView).bind(entry);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == 0) {
                return new CellViewHolder(headerView);
            }
            return new CellViewHolder(new EntryRow(context));
        }

        @Override
        public int getItemViewType(int position) {
            return position == 0 ? 0 : 1;
        }

        @Override
        public int getItemCount() {
            return visibleEntries.size() + 1;
        }
    }

    private class CellViewHolder extends RecyclerView.ViewHolder {
        public CellViewHolder(View itemView) {
            super(itemView);
        }
    }

    private class EntryRow extends FrameLayout {

        private final View dotView;
        private final GradientDrawable dotDrawable;
        private final TextView titleView;
        private final TextView dateView;
        private final TextView valueView;
        private final LinearLayout photoRow;
        private final BackupImageView previousAvatarView;
        private final BackupImageView newAvatarView;

        public EntryRow(Context context) {
            super(context);
            setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(7), Theme.getColor(Theme.key_listSelectorSDK21, getResourceProvider())));

            dotDrawable = new GradientDrawable();
            dotDrawable.setShape(GradientDrawable.OVAL);
            dotView = new View(context);
            dotView.setBackground(dotDrawable);
            addView(dotView, LayoutHelper.createFrame(10, 10, Gravity.TOP | Gravity.LEFT, 20, 20, 0, 0));

            LinearLayout textContainer = new LinearLayout(context);
            textContainer.setOrientation(LinearLayout.VERTICAL);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
            textContainer.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            dateView = new TextView(context);
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            dateView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            textContainer.addView(dateView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

            valueView = new TextView(context);
            valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            valueView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            valueView.setVisibility(GONE);
            textContainer.addView(valueView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

            photoRow = new LinearLayout(context);
            photoRow.setOrientation(LinearLayout.HORIZONTAL);
            photoRow.setGravity(Gravity.CENTER_VERTICAL);
            photoRow.setVisibility(GONE);

            LinearLayout previousColumn = new LinearLayout(context);
            previousColumn.setOrientation(LinearLayout.VERTICAL);
            previousColumn.setGravity(Gravity.CENTER_HORIZONTAL);
            previousAvatarView = new BackupImageView(context);
            previousAvatarView.setRoundRadius(AndroidUtilities.dp(22));
            previousColumn.addView(previousAvatarView, LayoutHelper.createLinear(44, 44));
            TextView previousLabel = new TextView(context);
            previousLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            previousLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            previousLabel.setText(R.string.ContactChangesPhotoPrev);
            previousLabel.setGravity(Gravity.CENTER);
            previousColumn.addView(previousLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            TextView arrowView = new TextView(context);
            arrowView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            arrowView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            arrowView.setText("→");
            arrowView.setGravity(Gravity.CENTER);

            LinearLayout newColumn = new LinearLayout(context);
            newColumn.setOrientation(LinearLayout.VERTICAL);
            newColumn.setGravity(Gravity.CENTER_HORIZONTAL);
            newAvatarView = new BackupImageView(context);
            newAvatarView.setRoundRadius(AndroidUtilities.dp(22));
            newColumn.addView(newAvatarView, LayoutHelper.createLinear(44, 44));
            TextView newLabel = new TextView(context);
            newLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            newLabel.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
            newLabel.setText(R.string.ContactChangesPhotoNew);
            newLabel.setGravity(Gravity.CENTER);
            newColumn.addView(newLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            photoRow.addView(previousColumn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
            photoRow.addView(arrowView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
            photoRow.addView(newColumn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
            textContainer.addView(photoRow, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));

            addView(textContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.LEFT, 44, 10, 16, 10));

            View divider = new View(context);
            divider.setBackgroundColor(Theme.getColor(Theme.key_divider, getResourceProvider()));
            addView(divider, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 1, Gravity.BOTTOM | Gravity.LEFT, 44, 0, 0, 0));
        }

        public void bind(JSONObject entry) {
            try {
                String field = entry.optString("field", "");
                titleView.setText(getTypeLabel(field));
                dateView.setText(ForkContactChangesStore.formatDate(entry.optLong("t", 0)));

                String value = null;
                String from = entry.optString("from", "");
                String to = entry.optString("to", "");
                if (!ForkContactChangesStore.FIELD_PHOTO.equals(field) && (from.length() > 0 || to.length() > 0)) {
                    value = LocaleController.formatString(R.string.ContactChangesPrevious, from.length() == 0 ? "—" : from)
                            + "\n"
                            + LocaleController.formatString(R.string.ContactChangesNew, to.length() == 0 ? "—" : to);
                }
                if (value == null) {
                    valueView.setVisibility(GONE);
                } else {
                    valueView.setVisibility(VISIBLE);
                    valueView.setText(value);
                }

                TLRPC.FileLocation previousLocation = ForkContactChangesStore.parseFileLocation(entry.optString("fromLoc", null));
                TLRPC.FileLocation newLocation = ForkContactChangesStore.parseFileLocation(entry.optString("toLoc", null));
                boolean hasPhoto = previousLocation != null || newLocation != null;
                photoRow.setVisibility(hasPhoto ? VISIBLE : GONE);
                if (hasPhoto) {
                    if (previousLocation != null) {
                        previousAvatarView.setImage(ImageLocation.getForLocal(previousLocation), "50_50", avatarDrawable, null);
                    } else {
                        previousAvatarView.setImageDrawable(null);
                    }
                    if (newLocation != null) {
                        newAvatarView.setImage(ImageLocation.getForLocal(newLocation), "50_50", avatarDrawable, null);
                    } else {
                        newAvatarView.setImageDrawable(null);
                    }
                }
                dotDrawable.setColor(ForkContactChangesStore.getAvatarColor(contactName));
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
    }

    @Override
    public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) {
            return false;
        }
        filterIndex = ForkContactChangesStore.getDetailFilter(0);
        reloadEntries();
        return true;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(contactName);
        actionBar.setSubtitle(LocaleController.getString(R.string.ContactChangesTitle));
        actionBar.setCastShadows(false);
        actionBar.setAddToContainer(true);
        actionBar.createMenu().addItem(MENU_FILTER, R.drawable.ic_contact_filter);
        actionBar.createMenu().addItem(MENU_DELETE, R.drawable.msg_delete);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_FILTER) {
                    showFilterSheet();
                } else if (id == MENU_DELETE) {
                    confirmDeleteContact();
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
        createHeaderView(context);
        adapter = new ListAdapter(context);
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new RecyclerListView.OnItemLongClickListenerExtended() {
            @Override
            public boolean onItemClick(View view, int position, float x, float y) {
                int index = position - 1;
                if (index < 0 || index >= visibleEntries.size()) {
                    return false;
                }
                confirmDeleteEntry(visibleEntries.get(index));
                return true;
            }
        });
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        applyFilter();
        return fragmentView;
    }

    private void createHeaderView(Context context) {
        headerView = new LinearLayout(context);
        headerView.setOrientation(LinearLayout.VERTICAL);
        headerView.setGravity(Gravity.CENTER_HORIZONTAL);
        headerView.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(14), AndroidUtilities.dp(16), AndroidUtilities.dp(14));

        FrameLayout avatarContainer = new FrameLayout(context);
        headerAvatarView = new BackupImageView(context);
        headerAvatarView.setRoundRadius(AndroidUtilities.dp(32));
        avatarContainer.addView(headerAvatarView, LayoutHelper.createFrame(64, 64));
        headerLetterView = new TextView(context);
        headerLetterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 24);
        headerLetterView.setTypeface(Typeface.DEFAULT_BOLD);
        headerLetterView.setGravity(Gravity.CENTER);
        headerLetterView.setTextColor(Color.WHITE);
        avatarContainer.addView(headerLetterView, LayoutHelper.createFrame(64, 64));
        headerView.addView(avatarContainer, LayoutHelper.createFrame(64, 64, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 10));

        TextView nameView = new TextView(context);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        nameView.setTypeface(AndroidUtilities.bold());
        nameView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setGravity(Gravity.CENTER);
        nameView.setText(contactName);
        headerView.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        headerCountView = new TextView(context);
        headerCountView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        headerCountView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, getResourceProvider()));
        headerCountView.setGravity(Gravity.CENTER);
        headerView.addView(headerCountView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        View divider = new View(context);
        divider.setBackgroundColor(Theme.getColor(Theme.key_divider, getResourceProvider()));
        headerView.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 12, 0, 0));
    }

    private void setupHeader() {
        if (headerView == null) {
            return;
        }
        user = ForkContactChangesStore.findUserByUserIds(userIds);
        if (user != null) {
            avatarDrawable.setInfo(currentAccount, user);
            headerAvatarView.setImage(ImageLocation.getForUserOrChat(user, ImageLocation.TYPE_SMALL), "80_80", avatarDrawable, user);
            headerAvatarView.setVisibility(View.VISIBLE);
            headerLetterView.setVisibility(View.INVISIBLE);
        } else {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setShape(GradientDrawable.OVAL);
            drawable.setColor(ForkContactChangesStore.getAvatarColor(contactName));
            headerLetterView.setBackground(drawable);
            headerLetterView.setText(contactName.length() > 0 ? contactName.substring(0, 1).toUpperCase() : "?");
            headerLetterView.setVisibility(View.VISIBLE);
            headerAvatarView.setVisibility(View.INVISIBLE);
        }
    }

    private void updateHeaderCount() {
        TextView countView = headerCountView;
        if (countView == null) {
            return;
        }
        if (filterIndex == 0) {
            countView.setText(LocaleController.formatString(R.string.ContactChangesCount, allEntries.size()));
        } else {
            countView.setText(LocaleController.formatString(R.string.ContactChangesFilteredCount, visibleEntries.size(), allEntries.size()));
        }
    }

    private boolean firstReload = true;

    private void reloadEntries() {
        ArrayList<JSONObject> freshEntries = ForkContactChangesStore.getEntriesFor(userIds, usernames);
        if (freshEntries.isEmpty() && firstReload && passedEntries != null && !passedEntries.isEmpty()) {
            // Fall back to the snapshot taken when the list page opened this screen,
            // e.g. when the log was cleared in between. Later reloads always use the
            // store so deleted entries never reappear.
            allEntries.clear();
            allEntries.addAll(passedEntries);
        } else {
            allEntries.clear();
            allEntries.addAll(freshEntries);
        }
        firstReload = false;
        applyFilter();
    }

    private void applyFilter() {
        visibleEntries.clear();
        for (int a = 0; a < allEntries.size(); a++) {
            JSONObject entry = allEntries.get(a);
            if (entry != null && matchesFilter(entry, filterIndex)) {
                visibleEntries.add(entry);
            }
        }
        TextView emptyView = emptyTextView;
        if (emptyView != null) {
            emptyView.setText(filterIndex == 0 ? LocaleController.getString(R.string.ContactChangesEmpty) : LocaleController.getString(R.string.ContactChangesFilterEmpty));
            emptyView.setVisibility(visibleEntries.isEmpty() ? View.VISIBLE : View.GONE);
        }
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
        updateHeaderCount();
    }

    private void showFilterSheet() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        CharSequence[] items = new CharSequence[]{
                LocaleController.getString(R.string.ContactChangesFilterAll),
                LocaleController.getString(R.string.ContactChangesFilterPhoto),
                LocaleController.getString(R.string.ContactChangesFilterPhotoRemove),
                LocaleController.getString(R.string.ContactChangesFilterPhone),
                LocaleController.getString(R.string.ContactChangesFilterName),
                LocaleController.getString(R.string.ContactChangesFilterUsername),
                LocaleController.getString(R.string.ContactChangesFilterBio),
                LocaleController.getString(R.string.ContactChangesFilterBlocked),
                LocaleController.getString(R.string.ContactChangesFilterUnblocked)
        };
        int[] icons = new int[]{
                R.drawable.ic_contact_filter,
                R.drawable.outline_profile_photo,
                R.drawable.outline_profile_photo,
                R.drawable.outline_profile_call_24,
                R.drawable.outline_profile_edit_24,
                R.drawable.ic_contact_changes_mention,
                R.drawable.ic_contact_changes_bio,
                R.drawable.ic_contact_changes_block,
                R.drawable.ic_contact_changes_block
        };
        BottomSheet.Builder builder = new BottomSheet.Builder(context, false, getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.ContactChangesFilter));
        builder.setCellType(BottomSheet.Builder.CELL_TYPE_CALL);
        builder.setItems(items, icons, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                if (filterIndex != which) {
                    filterIndex = which;
                    ForkContactChangesStore.setDetailFilter(filterIndex);
                    applyFilter();
                }
            }
        });
        builder.selectedPos(filterIndex);
        BottomSheet sheet = builder.create();
        ArrayList<BottomSheet.BottomSheetCell> itemViews = sheet.getItemViews();
        for (int a = 0; a < itemViews.size(); a++) {
            itemViews.get(a).setChecked(a == filterIndex);
        }
        showDialog(sheet);
    }

    private void confirmDeleteContact() {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(LocaleController.formatString(R.string.ContactChangesDeleteContact, contactName));
        builder.setMessage(LocaleController.getString(R.string.ContactChangesDeleteContactConfirm));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.ContactChangesDelete), new AlertDialog.OnButtonClickListener() {
            @Override
            public void onClick(AlertDialog dialog, int which) {
                if (ForkContactChangesStore.deleteEntriesFor(userIds, usernames) > 0) {
                    finishFragment();
                }
            }
        });
        showDialog(builder.create());
    }

    private void confirmDeleteEntry(final JSONObject entry) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context, getResourceProvider());
        builder.setTitle(LocaleController.getString(R.string.ContactChangesDeleteEntry));
        builder.setMessage(LocaleController.getString(R.string.ContactChangesDeleteEntryConfirm));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.ContactChangesDelete), new AlertDialog.OnButtonClickListener() {
            @Override
            public void onClick(AlertDialog dialog, int which) {
                if (ForkContactChangesStore.deleteEntry(entry)) {
                    reloadEntries();
                }
            }
        });
        showDialog(builder.create());
    }

    private static boolean matchesFilter(JSONObject entry, int filter) {
        String field = entry.optString("field", "");
        switch (filter) {
            case 1:
                return ForkContactChangesStore.FIELD_PHOTO.equals(field) && hasPhoto(entry);
            case 2:
                return ForkContactChangesStore.FIELD_PHOTO.equals(field) && !hasPhoto(entry);
            case 3:
                return ForkContactChangesStore.FIELD_PHONE.equals(field);
            case 4:
                return ForkContactChangesStore.FIELD_FIRST_NAME.equals(field) || ForkContactChangesStore.FIELD_LAST_NAME.equals(field);
            case 5:
                return ForkContactChangesStore.FIELD_USERNAME.equals(field);
            case 6:
                return ForkContactChangesStore.FIELD_BIO.equals(field);
            case 7:
                return ForkContactChangesStore.FIELD_BLOCKED.equals(field);
            case 8:
                return ForkContactChangesStore.FIELD_UNBLOCKED.equals(field);
            default:
                return true;
        }
    }

    private static boolean hasPhoto(JSONObject entry) {
        return entry.optLong("pid", 0) != 0 || !TextUtils.isEmpty(entry.optString("toLoc", ""));
    }

    private static String getTypeLabel(String field) {
        if (ForkContactChangesStore.FIELD_FIRST_NAME.equals(field) || ForkContactChangesStore.FIELD_LAST_NAME.equals(field)) {
            return LocaleController.getString(R.string.ContactChangesTypeName);
        }
        if (ForkContactChangesStore.FIELD_USERNAME.equals(field)) {
            return LocaleController.getString(R.string.ContactChangesTypeUsername);
        }
        if (ForkContactChangesStore.FIELD_PHONE.equals(field)) {
            return LocaleController.getString(R.string.ContactChangesTypePhone);
        }
        if (ForkContactChangesStore.FIELD_BIO.equals(field)) {
            return LocaleController.getString(R.string.ContactChangesTypeBio);
        }
        if (ForkContactChangesStore.FIELD_PHOTO.equals(field)) {
            return LocaleController.getString(R.string.ContactChangesTypePhoto);
        }
        if (ForkContactChangesStore.FIELD_BLOCKED.equals(field) || ForkContactChangesStore.FIELD_UNBLOCKED.equals(field)) {
            return LocaleController.getString(ForkContactChangesStore.FIELD_BLOCKED.equals(field) ? R.string.ContactChangesFilterBlocked : R.string.ContactChangesFilterUnblocked);
        }
        return field;
    }
}
