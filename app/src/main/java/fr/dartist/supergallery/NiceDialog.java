package fr.dartist.supergallery;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * « Joli encadré » maison qui remplace tous les dialogues système gris
 * carrés de l'application : coins très
 * arrondis, fond sombre #1C1C22 (blanc en thème clair), bordure fine,
 * icône dans un carré arrondi teinté de l'accent, boutons pilules,
 * fond assombri et entrée douce (fondu + légère montée).
 *
 * L'API Builder reprend le sous-ensemble d'AlertDialog.Builder utilisé
 * dans l'application pour que chaque écran garde exactement le même
 * comportement (titres, messages, champs, listes, boutons).
 *
 * Les dialogues imposés par Android (corbeille système, empreinte,
 * partage, permissions, installation) ne passent pas par ici : Android
 * les dessine lui-même et ils ne sont pas restylables.
 */
public final class NiceDialog extends Dialog {

    /** Même signature que DialogInterface.OnClickListener. */
    public interface OnClickListener {
        void onClick(NiceDialog dialog, int which);
    }

    public static final int BUTTON_POSITIVE = -1;
    public static final int BUTTON_NEGATIVE = -2;
    public static final int BUTTON_NEUTRAL = -3;

    private static final int RED = 0xFFE5484D;
    /** Position des longues listes, retrouvée à la réouverture. */
    private static final ScrollKeeper LIST_KEEPER = new ScrollKeeper();

    private final Builder builder;
    private final Theme theme;
    private TextView messageView;

    private NiceDialog(Builder builder) {
        super(builder.context);
        this.builder = builder;
        this.theme = Theme.from(builder.context, new Store(builder.context));
    }

    private int dp(int value) {
        return Math.round(value
                * getContext().getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        return drawable;
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color),
                Color.blue(color));
    }

    /** Icône déduite du titre, comme les carrés violets du menu ⋮. */
    private int iconForTitle(String title) {
        String t = title == null ? "" : title.toLowerCase(Locale.FRENCH);
        if (t.contains("coffre")) return IconView.LOCK;
        if (t.contains("supprimer") || t.contains("corbeille")) return IconView.TRASH;
        if (t.contains("mise à jour") || t.contains("nouveaut")) return IconView.SPARKLES;
        if (t.contains("pin") || t.contains("confidentialité")
                || t.contains("autorisation")) return IconView.SHIELD;
        if (t.contains("trier")) return IconView.SORT;
        if (t.contains("filtrer")) return IconView.FILTER;
        if (t.contains("grille")) return IconView.GRID;
        if (t.contains("album")) return IconView.ALBUMS;
        if (t.contains("appareil photo")) return IconView.CAMERA;
        if (t.contains("date")) return IconView.CALENDAR;
        if (t.contains("pivoter")) return IconView.ROTATE;
        if (t.contains("copier") || t.contains("déplacer")) return IconView.COPY;
        if (t.contains("restaurer") || t.contains("réinitialiser")) return IconView.UNDO;
        if (t.contains("enregistrer")) return IconView.CHECK;
        if (t.contains("quitter")) return IconView.CLOSE;
        if (t.contains("renommer") || t.contains("nom") || t.contains("texte")
                || t.contains("emoji")) return IconView.PENCIL;
        if (t.contains("photo")) return IconView.PHOTO;
        return IconView.INFO;
    }

    private boolean destructive() {
        String t = (builder.title == null ? "" : builder.title.toString())
                .toLowerCase(Locale.FRENCH);
        String p = (builder.positiveText == null ? ""
                : builder.positiveText.toString()).toLowerCase(Locale.FRENCH);
        return t.contains("supprimer") || t.contains("vider")
                || p.contains("supprimer") || p.equals("vider")
                || p.equals("remplacer") || p.equals("quitter")
                || p.contains("réinitialiser");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0.55f);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        setCancelable(builder.cancelable);
        setCanceledOnTouchOutside(builder.cancelable);

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(20), dp(22), dp(18));
        int cardColor = theme.dark ? 0xFF1C1C22 : 0xFFFFFFFF;
        card.setBackground(rounded(cardColor, 28, theme.divider));
        card.setElevation(dp(12));

        // En-tête : icône dans un carré arrondi teinté + titre gras.
        boolean danger = destructive();
        int iconColor = danger ? RED : theme.accent;
        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout tile = new FrameLayout(getContext());
        tile.setBackground(rounded(withAlpha(iconColor, theme.dark ? 46 : 34),
                14, 0));
        IconView icon = new IconView(getContext(), iconForTitle(builder.title == null ? null
                        : builder.title.toString()),
                iconColor);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(24), dp(24));
        iconParams.gravity = Gravity.CENTER;
        tile.addView(icon, iconParams);
        header.addView(tile, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = new TextView(getContext());
        title.setText(builder.title == null ? "" : builder.title);
        title.setTextSize(19);
        title.setTypeface(Fonts.bold(getContext()));
        title.setTextColor(theme.text);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMargins(dp(14), 0, 0, 0);
        header.addView(title, titleParams);
        card.addView(header);

        if (builder.message != null && builder.message.length() > 0) {
            messageView = new TextView(getContext());
            messageView.setText(builder.message);
            messageView.setTextSize(15);
            messageView.setTextColor(theme.muted);
            messageView.setLineSpacing(dp(3), 1f);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(14), 0, 0);
            card.addView(messageView, params);
        }

        if (builder.view != null) {
            styleCustomView(builder.view);
            if (builder.view.getParent() instanceof ViewGroup) {
                ((ViewGroup) builder.view.getParent()).removeView(builder.view);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(16), 0, 0);
            card.addView(builder.view, params);
        }

        if (builder.items != null) {
            card.addView(buildItems(danger));
        }

        View buttons = buildButtons(danger);
        if (buttons != null) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(0, dp(20), 0, 0);
            card.addView(buttons, params);
        }

        // Le contenu défile si l'écran est petit, sans déborder.
        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card);
        int screenWidth = getContext().getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(Math.round(screenWidth * 0.92f), dp(420));
        FrameLayout root = new FrameLayout(getContext());
        root.setPadding(dp(12), dp(24), dp(12), dp(24));
        // Taper à côté de l'encadré le referme (sauf encadré bloquant).
        root.setOnClickListener(v -> {
            if (builder.cancelable) dismiss();
        });
        card.setClickable(true);
        int screenHeight = getContext().getResources()
                .getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams scrollParams = new FrameLayout.LayoutParams(
                width, ViewGroup.LayoutParams.WRAP_CONTENT);
        scroll.setLayoutParams(scrollParams);
        // Plafond de hauteur : jamais plus de 86 % de l'écran.
        root.post(() -> {
            if (scroll.getHeight() > screenHeight * 0.86f) {
                scrollParams.height = Math.round(screenHeight * 0.86f);
                scroll.setLayoutParams(scrollParams);
            }
        });
        scrollParams.gravity = Gravity.CENTER;
        root.addView(scroll, scrollParams);
        setContentView(root);
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }

        // Entrée douce : fondu + légère montée.
        card.setAlpha(0f);
        card.setTranslationY(dp(26));
        card.animate().alpha(1f).translationY(0f).setDuration(230)
                .setInterpolator(new DecelerateInterpolator()).start();

        EditText input = findEditText(builder.view);
        if (input != null) {
            input.requestFocus();
            if (window != null) {
                window.setSoftInputMode(
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
        }
    }

    private View buildItems(boolean danger) {
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < builder.items.length; i++) {
            final int which = i;
            boolean selected = builder.singleChoice && i == builder.checkedItem;
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), 0, dp(14), 0);
            row.setBackground(rounded(
                    selected ? withAlpha(theme.accent, theme.dark ? 40 : 28)
                            : (theme.dark ? 0xFF24242E : 0xFFF0F0F4),
                    16, 0));
            TextView label = new TextView(getContext());
            label.setText(builder.items[i]);
            label.setTextSize(16);
            label.setTextColor(theme.text);
            if (selected) label.setTypeface(Fonts.bold(getContext()));
            row.addView(label, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (builder.singleChoice) {
                FrameLayout bubble = new FrameLayout(getContext());
                bubble.setBackground(rounded(
                        selected ? theme.accent : Color.TRANSPARENT, 12,
                        selected ? 0 : theme.divider));
                if (selected) {
                    IconView check = new IconView(getContext(), IconView.CHECK,
                            theme.onAccent);
                    FrameLayout.LayoutParams checkParams =
                            new FrameLayout.LayoutParams(dp(14), dp(14));
                    checkParams.gravity = Gravity.CENTER;
                    bubble.addView(check, checkParams);
                }
                row.addView(bubble, new LinearLayout.LayoutParams(dp(24), dp(24)));
            } else {
                IconView chevron = new IconView(getContext(), IconView.CHEVRON,
                        theme.muted);
                row.addView(chevron, new LinearLayout.LayoutParams(dp(18), dp(18)));
            }
            row.setOnClickListener(v -> {
                if (builder.itemsListener != null) {
                    builder.itemsListener.onClick(this, which);
                }
                // Comme AlertDialog : le choix referme l'encadré (les
                // écrans qui appelaient dismiss() eux-mêmes restent justes).
                dismiss();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
            params.setMargins(0, i == 0 ? dp(16) : dp(8), 0, 0);
            list.addView(row, params);
        }
        if (builder.items.length > 7) {
            ScrollView scroll = new ScrollView(getContext());
            scroll.setVerticalScrollBarEnabled(false);
            String key = "dialog-" + builder.title + "-"
                    + builder.items.length + "-"
                    + (builder.items.length > 0 ? builder.items[0] : "");
            if (!LIST_KEEPER.has(key) && builder.singleChoice
                    && builder.checkedItem > 0) {
                // Première ouverture : l'élément coché est visible.
                LIST_KEEPER.setScroll(key, 0,
                        Math.max(0, (builder.checkedItem - 2) * dp(60)));
            }
            LIST_KEEPER.register(scroll, key);
            scroll.addView(list);
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(7 * 60)));
            return scroll;
        }
        return list;
    }

    private TextView pillButton(CharSequence text, int background, int foreground,
                                boolean bold, OnClickListener listener, int which) {
        TextView button = new TextView(getContext());
        button.setText(text);
        button.setTextSize(15);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(foreground);
        if (bold) button.setTypeface(Fonts.bold(getContext()));
        button.setBackground(rounded(background, 999, 0));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setSingleLine(true);
        button.setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onClick(this, which);
        });
        return button;
    }

    private View buildButtons(boolean danger) {
        int count = (builder.positiveText != null ? 1 : 0)
                + (builder.negativeText != null ? 1 : 0)
                + (builder.neutralText != null ? 1 : 0);
        if (count == 0) return null;
        int secondaryBg = theme.dark ? 0xFF2A2A33 : 0xFFECECF1;
        int positiveBg = danger ? RED : theme.accent;

        boolean stack = count == 3
                || (builder.positiveText != null && builder.positiveText.length() > 18)
                || (builder.negativeText != null && builder.negativeText.length() > 18);
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (stack) {
            if (builder.positiveText != null) {
                box.addView(pillButton(builder.positiveText, positiveBg,
                        theme.onAccent, true, builder.positiveListener,
                        BUTTON_POSITIVE), stackParams(true));
            }
            if (builder.neutralText != null) {
                box.addView(pillButton(builder.neutralText, secondaryBg,
                        theme.text, false, builder.neutralListener,
                        BUTTON_NEUTRAL), stackParams(false));
            }
            if (builder.negativeText != null) {
                box.addView(pillButton(builder.negativeText, secondaryBg,
                        theme.text, false, builder.negativeListener,
                        BUTTON_NEGATIVE), stackParams(false));
            }
        } else {
            if (builder.negativeText != null) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, dp(50), 1f);
                if (builder.positiveText != null) params.setMargins(0, 0, dp(10), 0);
                box.addView(pillButton(builder.negativeText, secondaryBg,
                        theme.text, false, builder.negativeListener,
                        BUTTON_NEGATIVE), params);
            }
            if (builder.neutralText != null) {
                box.addView(pillButton(builder.neutralText, secondaryBg,
                        theme.text, false, builder.neutralListener,
                        BUTTON_NEUTRAL),
                        new LinearLayout.LayoutParams(0, dp(50), 1f));
            }
            if (builder.positiveText != null) {
                box.addView(pillButton(builder.positiveText, positiveBg,
                        theme.onAccent, true, builder.positiveListener,
                        BUTTON_POSITIVE),
                        new LinearLayout.LayoutParams(0, dp(50), 1f));
            }
        }
        return box;
    }

    private LinearLayout.LayoutParams stackParams(boolean first) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        if (!first) params.setMargins(0, dp(10), 0, 0);
        return params;
    }

    /** Champs de saisie et textes intégrés au même style que l'encadré. */
    private void styleCustomView(View view) {
        if (view == null) return;
        if (view instanceof EditText) {
            EditText input = (EditText) view;
            input.setBackground(rounded(
                    theme.dark ? 0xFF24242E : 0xFFF0F0F4, 16, theme.divider));
            input.setTextColor(theme.text);
            input.setHintTextColor(theme.muted);
            input.setTextSize(16);
            input.setPadding(dp(16), dp(14), dp(16), dp(14));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                styleCustomView(group.getChildAt(i));
            }
        }
    }

    private EditText findEditText(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText found = findEditText(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Met à jour le message d'un encadré de progression déjà affiché. */
    public void setMessage(CharSequence message) {
        builder.message = message;
        if (messageView != null) messageView.setText(message);
    }

    // ---- Retours d'action sans encart flottant (plus aucun Toast) ---------

    /**
     * Un retour d'action ne mérite un encadré que s'il porte une erreur ou
     * une information que l'écran ne montre pas déjà. Les succès (favori,
     * copie, thème, colonnes…) se voient dans l'écran : cœur rempli,
     * badge, état du bouton — aucun encart. Les progressions (« … ») se
     * voient dans l'écran aussi.
     */
    public static boolean isImportantFeedback(String message) {
        return FeedbackLogic.isImportant(message);
    }

    private static String lastFeedback;
    private static long lastFeedbackAt;

    /**
     * Remplace l'ancien toast : succès et progressions silencieux (le
     * visuel de l'écran suffit), erreurs et informations importantes en
     * joli encadré. Jamais d'encart flottant en bas de l'écran.
     */
    public static void feedback(Activity activity, String message) {
        if (activity == null || message == null) return;
        if (!isImportantFeedback(message)) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            long now = System.currentTimeMillis();
            if (message.equals(lastFeedback) && now - lastFeedbackAt < 1500) return;
            lastFeedback = message;
            lastFeedbackAt = now;
            new Builder(activity)
                    .setTitle("Information")
                    .setMessage(message)
                    .setPositiveButton("OK", null)
                    .show();
        });
    }

    /** Encadré de progression (remplace ProgressDialog). */
    public static NiceDialog showProgress(Activity activity, String title,
                                          String message) {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        ProgressBar bar = new ProgressBar(activity);
        bar.setIndeterminate(true);
        Theme progressTheme = Theme.from(activity, new Store(activity));
        bar.setIndeterminateTintList(
                android.content.res.ColorStateList.valueOf(progressTheme.accent));
        layout.addView(bar, new LinearLayout.LayoutParams(dp(activity, 34),
                dp(activity, 34)));
        TextView label = new TextView(activity);
        label.setText(message);
        label.setTextSize(15);
        Theme theme = Theme.from(activity, new Store(activity));
        label.setTextColor(theme.muted);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(activity, 16), 0, 0, 0);
        layout.addView(label, params);
        return new Builder(activity)
                .setTitle(title)
                .setView(layout)
                .setCancelable(false)
                .show();
    }

    private static int dp(Context context, int value) {
        return Math.round(value
                * context.getResources().getDisplayMetrics().density);
    }

    /** Même sous-ensemble d'API que AlertDialog.Builder. */
    public static final class Builder {
        private final Context context;
        private CharSequence title;
        private CharSequence message;
        private View view;
        private CharSequence[] items;
        private boolean singleChoice;
        private int checkedItem = -1;
        private OnClickListener itemsListener;
        private CharSequence positiveText;
        private OnClickListener positiveListener;
        private CharSequence negativeText;
        private OnClickListener negativeListener;
        private CharSequence neutralText;
        private OnClickListener neutralListener;
        private boolean cancelable = true;

        public Builder(Context context) {
            this.context = context;
        }

        public Builder setTitle(CharSequence title) {
            this.title = title;
            return this;
        }

        public Builder setMessage(CharSequence message) {
            this.message = message;
            return this;
        }

        public Builder setView(View view) {
            this.view = view;
            return this;
        }

        public Builder setItems(CharSequence[] items, OnClickListener listener) {
            this.items = items;
            this.singleChoice = false;
            this.itemsListener = listener;
            return this;
        }

        public Builder setSingleChoiceItems(CharSequence[] items, int checkedItem,
                                            OnClickListener listener) {
            this.items = items;
            this.singleChoice = true;
            this.checkedItem = checkedItem;
            this.itemsListener = listener;
            return this;
        }

        public Builder setPositiveButton(CharSequence text, OnClickListener listener) {
            this.positiveText = text;
            this.positiveListener = listener;
            return this;
        }

        public Builder setNegativeButton(CharSequence text, OnClickListener listener) {
            this.negativeText = text;
            this.negativeListener = listener;
            return this;
        }

        public Builder setNeutralButton(CharSequence text, OnClickListener listener) {
            this.neutralText = text;
            this.neutralListener = listener;
            return this;
        }

        public Builder setCancelable(boolean cancelable) {
            this.cancelable = cancelable;
            return this;
        }

        public NiceDialog create() {
            return new NiceDialog(this);
        }

        public NiceDialog show() {
            NiceDialog dialog = create();
            dialog.show();
            return dialog;
        }
    }
}
