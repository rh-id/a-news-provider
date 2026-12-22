package m.co.rh.id.a_news_provider.app.ui.component.rss;

import android.app.Activity;
import android.content.Context;
import android.text.Editable;
import android.text.method.LinkMovementMethod;
import android.text.TextWatcher;
import android.text.util.Linkify;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.android.volley.toolbox.ImageLoader;
import com.android.volley.toolbox.NetworkImageView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import co.rh.id.lib.rx3_utils.subject.SerialBehaviorSubject;
import co.rh.id.lib.rx3_utils.subject.SerialOptionalBehaviorSubject;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.BackpressureStrategy;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.subjects.BehaviorSubject;
import m.co.rh.id.a_news_provider.R;
import m.co.rh.id.a_news_provider.app.provider.StatefulViewProvider;
import m.co.rh.id.a_news_provider.app.provider.command.DeleteRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.MarkAllReadCmd;
import m.co.rh.id.a_news_provider.app.provider.command.PauseRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.command.RenameRssFeedCmd;
import m.co.rh.id.a_news_provider.app.provider.command.ToggleNotifyRssChannelCmd;
import m.co.rh.id.a_news_provider.app.provider.component.LinkOpener;
import m.co.rh.id.a_news_provider.app.provider.component.notifier.RssChannelStateNotifier;
import m.co.rh.id.a_news_provider.app.provider.component.rx.RxDisposer;
import m.co.rh.id.a_news_provider.app.util.UiUtils;
import m.co.rh.id.a_news_provider.base.entity.RssChannel;
import m.co.rh.id.anavigator.StatefulView;
import m.co.rh.id.anavigator.component.RequireComponent;
import m.co.rh.id.aprovider.Provider;

public class RssChannelItemSV extends StatefulView<Activity> implements RequireComponent<Provider>, View.OnClickListener, View.OnLongClickListener {

    private transient BehaviorSubject<Map.Entry<RssChannel, Integer>> mRssChannelCountSubject;
    private SerialBehaviorSubject<Boolean> mEditModeSubject;
    private SerialOptionalBehaviorSubject<String> mImageUrlSubject;
    private SerialBehaviorSubject<String> mEditNameSubject;
    private transient Provider mSvProvider;
    private transient RssChannelStateNotifier mRssChannelStateNotifier;
    private transient RxDisposer mRxDisposer;
    private transient RenameRssFeedCmd mRenameRssFeedCmd;
    private transient DeleteRssChannelCmd mDeleteRssChannelCmd;
    private transient MarkAllReadCmd mMarkAllReadCmd;
    private transient PauseRssChannelCmd mPauseRssChannelCmd;
    private transient ToggleNotifyRssChannelCmd mToggleNotifyRssChannelCmd;
    private transient LinkOpener mLinkOpener;
    private transient int mPauseUnpauseAccessibilityActionId;
    private transient int mToggleNotifyAccessibilityActionId;

    private transient TextWatcher mNameTextWatcher;

    public RssChannelItemSV() {
        mEditModeSubject = new SerialBehaviorSubject<>(false);
        mImageUrlSubject = new SerialOptionalBehaviorSubject<>();
        mEditNameSubject = new SerialBehaviorSubject<>("");
    }

    @Override
    public void provideComponent(Provider provider) {
        mSvProvider = provider.get(StatefulViewProvider.class);
        mRssChannelStateNotifier = mSvProvider.get(RssChannelStateNotifier.class);
        mRxDisposer = mSvProvider.get(RxDisposer.class);
        mRenameRssFeedCmd = mSvProvider.get(RenameRssFeedCmd.class);
        mDeleteRssChannelCmd = mSvProvider.get(DeleteRssChannelCmd.class);
        mMarkAllReadCmd = mSvProvider.get(MarkAllReadCmd.class);
        mPauseRssChannelCmd = mSvProvider.get(PauseRssChannelCmd.class);
        mToggleNotifyRssChannelCmd = mSvProvider.get(ToggleNotifyRssChannelCmd.class);
        mLinkOpener = mSvProvider.get(LinkOpener.class);
        if (mRssChannelCountSubject == null) {
            mRssChannelCountSubject = BehaviorSubject.create();
        }
        if (mNameTextWatcher == null) {
            mNameTextWatcher = new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                    // leave blank
                }

                @Override
                public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                    // leave blank
                }

                @Override
                public void afterTextChanged(Editable editable) {
                    String s = editable.toString();
                    mEditNameSubject.onNext(s);
                    mRenameRssFeedCmd.validName(s);
                }
            };
        }
    }

    @Override
    protected View createView(Activity activity, ViewGroup container) {
        View view = activity.getLayoutInflater().inflate(R.layout.list_item_rss_channel, container, false);
        NetworkImageView networkImageViewIcon = view.findViewById(R.id.network_image_view_icon);
        TextView textName = view.findViewById(R.id.text_name);
        TextView textCount = view.findViewById(R.id.text_count);
        EditText editName = view.findViewById(R.id.input_text_name);
        Button buttonRename = view.findViewById(R.id.button_rename);
        Button buttonDelete = view.findViewById(R.id.button_delete);
        Button buttonCancel = view.findViewById(R.id.button_cancel);
        Button buttonLink = view.findViewById(R.id.button_link);
        Button buttonMarkAllRead = view.findViewById(R.id.button_mark_all_read);
        Button buttonPause = view.findViewById(R.id.button_pause);
        Button buttonToggleNotify = view.findViewById(R.id.button_toggle_notify);
        TextView textPaused = view.findViewById(R.id.text_paused);

        view.setOnClickListener(this);
        view.setLongClickable(true);
        view.setOnLongClickListener(this);
        addRowAccessibilityActions(view);
        editName.addTextChangedListener(mNameTextWatcher);
        buttonRename.setOnClickListener(this);
        buttonDelete.setOnClickListener(this);
        buttonCancel.setOnClickListener(this);
        buttonLink.setOnClickListener(this);
        buttonMarkAllRead.setOnClickListener(this);
        buttonPause.setOnClickListener(this);
        buttonToggleNotify.setOnClickListener(this);
        mRxDisposer.add("mRenameRssFeedCmd.getNameValidation",
                mRenameRssFeedCmd.liveNameValidation()
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(s -> {
                            if (!s.isEmpty()) {
                                editName.setError(s);
                            } else {
                                editName.setError(null);
                            }
                        })
        );
        mRxDisposer.add("mRenameRssFeedCmd.getRssChannel",
                mRenameRssFeedCmd.liveRssChannel()
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(rssChannel -> Toast
                                        .makeText(activity,
                                                activity.getString(R.string.rename_feed_to, rssChannel.feedName)
                                                , Toast.LENGTH_LONG).show(),
                                throwable -> Toast
                                        .makeText(activity,
                                                throwable.getMessage()
                                                , Toast.LENGTH_LONG).show())
        );
        mRxDisposer.add("mEditModeSubject",
                mEditModeSubject
                        .getSubject()
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(editMode -> {
                            Map.Entry<RssChannel, Integer> rssChannelCountEntry =
                                    mRssChannelCountSubject.getValue();
                            boolean isPaused = rssChannelCountEntry != null
                                    && rssChannelCountEntry.getKey().isPaused;
                            if (editMode) {
                                networkImageViewIcon.setVisibility(View.GONE);
                                textName.setVisibility(View.GONE);
                                textCount.setVisibility(View.GONE);
                                editName.setVisibility(View.VISIBLE);
                                buttonRename.setVisibility(View.VISIBLE);
                                buttonDelete.setVisibility(View.VISIBLE);
                                buttonCancel.setVisibility(View.VISIBLE);
                                buttonLink.setVisibility(View.VISIBLE);
                                buttonMarkAllRead.setVisibility(View.VISIBLE);
                                buttonPause.setVisibility(View.VISIBLE);
                                buttonToggleNotify.setVisibility(View.VISIBLE);
                                // post the request, editName is only made visible in this frame,
                                // an immediate accessibility focus request would be dropped
                                view.post(() -> {
                                    editName.performAccessibilityAction(
                                            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                                });
                            } else {
                                networkImageViewIcon.setVisibility(View.VISIBLE);
                                textName.setVisibility(View.VISIBLE);
                                textCount.setVisibility(View.VISIBLE);
                                editName.setVisibility(View.GONE);
                                buttonRename.setVisibility(View.GONE);
                                buttonDelete.setVisibility(View.GONE);
                                buttonCancel.setVisibility(View.GONE);
                                buttonLink.setVisibility(View.GONE);
                                buttonMarkAllRead.setVisibility(View.GONE);
                                buttonPause.setVisibility(View.GONE);
                                buttonToggleNotify.setVisibility(View.GONE);
                            }
                            // the paused badge and the row grey-out only apply outside edit mode
                            textPaused.setVisibility(!editMode && isPaused
                                    ? View.VISIBLE : View.GONE);
                            view.setAlpha(!editMode && isPaused ? 0.5f : 1f);
                        })
        );
        mRxDisposer.add("rssChannelUiChange", Flowable.combineLatest(
                        Flowable.fromObservable(mRssChannelCountSubject, BackpressureStrategy.BUFFER)
                                .debounce(100, TimeUnit.MILLISECONDS)
                                .observeOn(AndroidSchedulers.mainThread()),
                        mRssChannelStateNotifier.selectedRssChannel()
                                .debounce(100, TimeUnit.MILLISECONDS)
                                .observeOn(AndroidSchedulers.mainThread()),
                        (rssChannelCountEntry, rssChannelOptional) -> {
                            RssChannel rssChannel = rssChannelCountEntry.getKey();
                            if (rssChannel.title != null) {
                                textName.setText(rssChannel.feedName);
                                editName.setText(rssChannel.feedName);
                            }
                            if (rssChannel.imageUrl != null) {
                                mImageUrlSubject.onNext(rssChannel.imageUrl);
                                networkImageViewIcon.setVisibility(View.VISIBLE);
                            } else {
                                mImageUrlSubject.onNext(null);
                                networkImageViewIcon.setVisibility(View.GONE);
                            }
                            textCount.setText(rssChannelCountEntry.getValue().toString());

                            boolean isPaused = rssChannel.isPaused;
                            Boolean editModeValue = mEditModeSubject.getValue();
                            boolean editMode = editModeValue != null && editModeValue;
                            buttonPause.setText(isPaused ?
                                    R.string.unpause : R.string.pause);
                            buttonToggleNotify.setText(rssChannel.notifyEnabled ?
                                    R.string.notify_off : R.string.notify_on);
                            // the paused badge and the row grey-out only apply outside edit mode
                            textPaused.setVisibility(!editMode && isPaused
                                    ? View.VISIBLE : View.GONE);
                            view.setAlpha(!editMode && isPaused ? 0.5f : 1f);
                            // re-register the state-correct pause/unpause accessibility action
                            addPauseAccessibilityAction(view);
                            // re-register the state-correct notify on/off accessibility action
                            addToggleNotifyAccessibilityAction(view);

                            int selectedColor = UiUtils.getColorFromAttribute(activity, R.attr.colorOnPrimary);
                            if (rssChannelOptional.isPresent()) {
                                if (rssChannelOptional.get().id.equals(rssChannelCountEntry.getKey().id)) {
                                    selectedColor = ContextCompat.getColor(activity,
                                            R.color.daynight_gray_300_gray_600);
                                }
                            }
                            view.setBackgroundColor(selectedColor);
                            return true;
                        }).subscribe(aBoolean -> {
                })
        );
        mRxDisposer.add("setImageUrl",
                mImageUrlSubject.getSubject()
                        .debounce(100, TimeUnit.MILLISECONDS)
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(imageUrlOpt -> imageUrlOpt.ifPresent(s ->
                                networkImageViewIcon.setImageUrl(s,
                                        mSvProvider.get(ImageLoader.class)))));
        return view;
    }

    private void addRowAccessibilityActions(View rowView) {
        ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(R.string.edit_channel),
                (view, arguments) -> {
                    mEditModeSubject.onNext(!mEditModeSubject.getValue());
                    return true;
                });
        ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(R.string.rename),
                (view, arguments) -> {
                    renameChannel();
                    return true;
                });
        ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(R.string.delete),
                (view, arguments) -> {
                    deleteChannel();
                    return true;
                });
        ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(R.string.open_link),
                (view, arguments) -> {
                    openLink(view);
                    return true;
                });
        ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(R.string.menu_mark_all_read),
                (view, arguments) -> {
                    markAllRead();
                    return true;
                });
        addPauseAccessibilityAction(rowView);
        addToggleNotifyAccessibilityAction(rowView);
    }

    /**
     * Registers the row's pause/unpause accessibility action with the
     * state-correct label (the channel state at invocation time decides the
     * label), replacing any previously registered pause/unpause action.
     */
    private void addPauseAccessibilityAction(View rowView) {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        boolean isPaused = rssChannelCount != null && rssChannelCount.getKey().isPaused;
        if (mPauseUnpauseAccessibilityActionId != 0) {
            ViewCompat.removeAccessibilityAction(rowView, mPauseUnpauseAccessibilityActionId);
        }
        mPauseUnpauseAccessibilityActionId = ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(isPaused ?
                        R.string.unpause : R.string.pause),
                (view, arguments) -> {
                    togglePause();
                    return true;
                });
    }

    /**
     * Registers the row's notify on/off accessibility action with the
     * state-correct label (the channel state at invocation time decides the
     * label), replacing any previously registered notify action.
     */
    private void addToggleNotifyAccessibilityAction(View rowView) {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        boolean notifyEnabled = rssChannelCount != null && rssChannelCount.getKey().notifyEnabled;
        if (mToggleNotifyAccessibilityActionId != 0) {
            ViewCompat.removeAccessibilityAction(rowView, mToggleNotifyAccessibilityActionId);
        }
        mToggleNotifyAccessibilityActionId = ViewCompat.addAccessibilityAction(rowView,
                rowView.getContext().getString(notifyEnabled ?
                        R.string.accessibility_notify_off : R.string.accessibility_notify_on),
                (view, arguments) -> {
                    toggleNotify();
                    return true;
                });
    }

    @Override
    public void onClick(View view) {
        int viewId = view.getId();
        if (viewId == R.id.root_layout) {
            Boolean editMode = mEditModeSubject.getValue();
            if (editMode == null || !editMode) {
                Map.Entry<RssChannel, Integer> entry = mRssChannelCountSubject.getValue();
                if (entry != null) {
                    Optional<RssChannel> rssChannelOptional = mRssChannelStateNotifier.getSelectedRssChannel();
                    RssChannel clickedRssChannel = entry.getKey();
                    if (rssChannelOptional.isPresent()) {
                        if (clickedRssChannel.id.equals(rssChannelOptional.get().id)) {
                            clickedRssChannel = null;
                        }
                    }
                    mRssChannelStateNotifier.selectRssChannel(clickedRssChannel);
                }
            }
        } else if (viewId == R.id.button_rename) {
            renameChannel();
        } else if (viewId == R.id.button_delete) {
            deleteChannel();
        } else if (viewId == R.id.button_mark_all_read) {
            markAllRead();
        } else if (viewId == R.id.button_pause) {
            togglePause();
        } else if (viewId == R.id.button_toggle_notify) {
            toggleNotify();
        } else if (viewId == R.id.button_cancel) {
            mEditModeSubject.onNext(!mEditModeSubject.getValue());
        } else if (viewId == R.id.button_link) {
            openLink(view);
        }
    }

    private void renameChannel() {
        String feedName = mEditNameSubject.getValue();
        if (mRenameRssFeedCmd.validName(feedName)) {
            Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
            if (rssChannelCount != null) {
                mRenameRssFeedCmd.execute(rssChannelCount.getKey().id, feedName);
            }
        }
        mEditModeSubject.onNext(!mEditModeSubject.getValue());
    }

    private void deleteChannel() {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        if (rssChannelCount != null) {
            mDeleteRssChannelCmd.execute(rssChannelCount.getKey());
        }
        mEditModeSubject.onNext(!mEditModeSubject.getValue());
    }

    private void markAllRead() {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        if (rssChannelCount != null) {
            mMarkAllReadCmd.execute(rssChannelCount.getKey().id);
        }
        mEditModeSubject.onNext(!mEditModeSubject.getValue());
    }

    /**
     * Toggles the paused state of the current channel. When the write lands the
     * RssChangeNotifier event triggers an unread-count refresh and the adapter
     * rebinds this row via setRssChannelCount, which closes edit mode and shows
     * the paused badge/grey-out (same flow as rename/delete).
     */
    private void togglePause() {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        if (rssChannelCount != null) {
            RssChannel rssChannel = rssChannelCount.getKey();
            mPauseRssChannelCmd.execute(rssChannel.id, !rssChannel.isPaused);
        }
    }

    /**
     * Toggles the sync-notification opt-out of the current channel (issue #52).
     * When the write lands the RssChangeNotifier event triggers an unread-count
     * refresh and the adapter rebinds this row via setRssChannelCount, which
     * re-labels the button and the row's accessibility action (same flow as
     * the pause toggle).
     */
    private void toggleNotify() {
        Map.Entry<RssChannel, Integer> rssChannelCount = mRssChannelCountSubject.getValue();
        if (rssChannelCount != null) {
            RssChannel rssChannel = rssChannelCount.getKey();
            mToggleNotifyRssChannelCmd.execute(rssChannel.id, !rssChannel.notifyEnabled);
        }
    }

    private void openLink(View view) {
        Context context = view.getContext();
        String url = mRssChannelCountSubject.getValue().getKey().url;
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(context);
        materialAlertDialogBuilder.setTitle(context.getString(R.string.url).toUpperCase(Locale.ROOT));
        materialAlertDialogBuilder.setMessage(url);
        materialAlertDialogBuilder.setNegativeButton(R.string.copy, (dialog, which) -> {
            boolean copied = UiUtils.copyToClipboard(context, context.getString(R.string.copy), url);
            Toast.makeText(context,
                    copied ? R.string.copied_to_clipboard : android.R.string.cancel,
                    Toast.LENGTH_SHORT).show();
        });
        materialAlertDialogBuilder.setPositiveButton(android.R.string.ok, (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = materialAlertDialogBuilder.create();
        dialog.show();
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            Linkify.addLinks(message, Linkify.WEB_URLS);
            message.setMovementMethod(LinkMovementMethod.getInstance());
            // Linkify attached raw URLSpans; swap them for spans that honor the
            // "Open links in" preference (issue #35), TalkBack link semantics intact
            mLinkOpener.routeUrlSpans(message);
        }
    }

    @Override
    public boolean onLongClick(View view) {
        int viewId = view.getId();
        if (viewId == R.id.root_layout) {
            mEditModeSubject.onNext(!mEditModeSubject.getValue());
            return true;
        }
        return false;
    }

    @Override
    public void dispose(Activity activity) {
        super.dispose(activity);
        if (mSvProvider != null) {
            mSvProvider.dispose();
            mSvProvider = null;
        }
        if (mRssChannelCountSubject != null) {
            mRssChannelCountSubject.onComplete();
            mRssChannelCountSubject = null;
        }
        mRssChannelStateNotifier = null;
        mLinkOpener = null;
    }

    public void setRssChannelCount(Map.Entry<RssChannel, Integer> rssChannelCount) {
        if (mRssChannelCountSubject == null) {
            mRssChannelCountSubject = BehaviorSubject.createDefault(rssChannelCount);
        } else {
            mRssChannelCountSubject.onNext(rssChannelCount);
        }
        if (mEditModeSubject != null) {
            mEditModeSubject.onNext(false);
        }
    }
}
