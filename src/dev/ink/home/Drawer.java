package dev.ink.home;

import android.app.SearchManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.Collator;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static dev.ink.home.Ui.*;
import static android.view.Gravity.*;

/** One local index for the app tray, search and durable profile-specific pins. */
final class Drawer {
    private static final String PINS = "pinned_components_v1";
    private static final Pattern SEPARATORS = Pattern.compile("[\\p{M}\\p{Z}\\p{P}\\s]+");
    private final Home a;
    private final Ui u;
    private final LauncherApps apps;
    private final UserManager users;
    private final ArrayList<String> order = new ArrayList<>();
    private List<Entry> index = Collections.emptyList();
    private final ArrayList<Entry> visible = new ArrayList<>();
    private EditText input;
    private TextView status, webQuery, hint;
    private LinearLayout web;
    private ListView list;
    private ImageView clear;
    private boolean loading, dirty = true;
    private final LauncherApps.Callback packages = new LauncherApps.Callback() {
        @Override
        public void onPackageAdded(String pkg, UserHandle user) {
            invalidate();
        }
        @Override
        public void onPackageRemoved(String pkg, UserHandle user) {
            String prefix = profile(user) + ":" + pkg + "/";
            Workspaces.forgetPackage(a.prefs, prefix);
            if (order.removeIf(key -> key.startsWith(prefix)))
                save();
            invalidate();
        }
        @Override
        public void onPackageChanged(String pkg, UserHandle user) {
            invalidate();
        }
        @Override
        public void onPackagesAvailable(String[] pkgs, UserHandle user, boolean replacing) {
            invalidate();
        }
        @Override
        public void onPackagesUnavailable(String[] pkgs, UserHandle user, boolean replacing) {
            invalidate();
        }
    };

    Drawer(Home a) {
        this.a = a;
        u = a.u;
        apps = a.getSystemService(LauncherApps.class);
        users = a.getSystemService(UserManager.class);
        for (String key : a.prefs.getString(PINS, "").split("\n"))
            if (!key.isEmpty() && !order.contains(key))
                order.add(key);
        apps.registerCallback(packages, a.main);
    }

    void destroy() {
        apps.unregisterCallback(packages);
    }

    private long profile(UserHandle user) {
        long serial = users.getSerialNumberForUser(user);
        return serial >= 0 ? serial : -1L - user.hashCode();
    }

    private static String normalize(String s) {
        return SEPARATORS
                .matcher(Normalizer.normalize(s, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT))
                .replaceAll("");
    }

    private static final class Entry {
        final String name, key, id, letter;
        final ComponentName component;
        final UserHandle user;
        final boolean work;

        Entry(LauncherActivityInfo info, long serial) {
            user = info.getUser();
            component = info.getComponentName();
            String label = info.getLabel().toString().trim();
            name = label.isEmpty() ? component.getPackageName() : label;
            letter = name.substring(0, name.offsetByCodePoints(0, 1))
                             .toUpperCase(Locale.getDefault());
            key = normalize(name);
            id = serial + ":" + component.flattenToShortString();
            work = !user.equals(android.os.Process.myUserHandle());
        }
    }

    private List<String> defaults(List<Entry> choices) {
        // Use the phone's own handlers; never assume a particular vendor is installed.
        List<String> pins = new ArrayList<>();
        Intent[] roles = {new Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.org/")),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS),
                new Intent(Settings.ACTION_SETTINGS)};
        for (Intent role : roles) {
            try {
                ComponentName target = role.resolveActivity(a.getPackageManager());
                if (target == null)
                    continue;
                for (Entry e : choices)
                    if (!e.work && e.component.getPackageName().equals(target.getPackageName())) {
                        if (!pins.contains(e.id))
                            pins.add(e.id);
                        break;
                    }
            } catch (RuntimeException ignored) {
            }
            if (pins.size() == 4)
                break;
        }
        return pins;
    }

    private void save() {
        a.prefs.edit().putString(PINS, String.join("\n", order)).apply();
    }

    void invalidate() {
        dirty = true;
        load();
    }

    void load() {
        if (loading || !dirty || a.worker.isShutdown())
            return;
        loading = true;
        dirty = false;
        a.worker.execute(() -> {
            List<Entry> found = new ArrayList<>();
            try {
                for (UserHandle user : users.getUserProfiles()) {
                    try {
                        long serial = profile(user);
                        for (LauncherActivityInfo info : apps.getActivityList(null, user)) {
                            if (info.getComponentName().getPackageName().equals(a.getPackageName()))
                                continue;
                            try {
                                found.add(new Entry(info, serial));
                            } catch (RuntimeException ignored) {
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
            } catch (RuntimeException ignored) {
            }
            Collator sort = Collator.getInstance();
            sort.setStrength(Collator.PRIMARY);
            found.sort((x, y) -> sort.compare(x.name, y.name));
            List<String> initial =
                    a.prefs.contains(PINS) ? Collections.emptyList() : defaults(found);
            a.main.post(() -> {
                if (a.isDestroyed())
                    return;
                index = found;
                loading = false;
                if (!a.prefs.contains(PINS) && !initial.isEmpty()) {
                    order.addAll(initial);
                    save();
                }
                a.renderPins();
                if (input != null)
                    filter();
                if (dirty)
                    load();
            });
        });
    }

    private ArrayList<Entry> pinned() {
        ArrayList<Entry> result = new ArrayList<>();
        for (String id : order)
            for (Entry e : index)
                if (e.id.equals(id)) {
                    result.add(e);
                    break;
                }
        return result;
    }

    // App targets are just names. Touch bounds are generous but never painted,
    // even during a press, and there is no app-icon retrieval or bitmap cache.
    void pins(LinearLayout rail) {
        rail.removeAllViews();
        ArrayList<Entry> pins = pinned();
        rail.setMinimumHeight(0);
        rail.setVisibility(pins.isEmpty() ? View.GONE : View.VISIBLE);
        rail.setGravity(CENTER_HORIZONTAL);
        for (Entry entry : pins) {
            String title = entry.work ? entry.name + " · Work" : entry.name;
            TextView label = u.add(rail, u.plain(title, 20), FULL, FIT);
            label.setGravity(CENTER);
            label.setLetterSpacing(-.014f);
            label.setMinimumHeight(u.dp(48));
            label.setSingleLine(false);
            label.setMaxLines(2);
            u.pad(label, 8, 5);
            label.setOnClickListener(v -> launch(entry));
            label.setOnLongClickListener(v -> {
                menu(entry);
                return true;
            });
            u.tactile(label, .955f);
        }
    }

    private void changed() {
        save();
        a.renderPins();
        a.feedback();
    }

    private void toggle(Entry entry) {
        boolean removed = order.remove(entry.id);
        if (!removed) {
            if (!index.contains(entry)) {
                a.toast("App is no longer available");
                return;
            }
            order.add(entry.id);
        }
        changed();
        if (input != null)
            a.toast(entry.name + (removed ? " unpinned" : " pinned to Home"));
    }

    private void move(Entry e, Entry neighbor) {
        int i = order.indexOf(e.id), j = order.indexOf(neighbor.id);
        if (i >= 0 && j >= 0) {
            Collections.swap(order, i, j);
            changed();
        }
    }

    private void menu(Entry entry) {
        Ui.Menu m = u.new Menu(entry.name);
        ArrayList<Entry> pins = pinned();
        int i = 0;
        while (i < pins.size() && !entry.id.equals(pins.get(i).id)) i++;
        final int position = i;
        if (position < pins.size()) {
            m.choice("Unpin from Home", () -> toggle(entry));
            if (position > 0)
                m.choice("Move earlier", () -> move(entry, pins.get(position - 1)));
            if (position + 1 < pins.size())
                m.choice("Move later", () -> move(entry, pins.get(position + 1)));
        } else
            m.choice("Pin to Home", () -> toggle(entry));
        String first = Workspaces.recent(a.prefs);
        int n = Workspaces.active(a.prefs);
        String[] pair = Workspaces.split(a.prefs, n);
        if (pair != null && (entry.id.equals(pair[0]) || entry.id.equals(pair[1])))
            m.choice("Unpair split screen", () -> Workspaces.unpair(a.prefs, n));
        else if (!entry.work && Workspaces.canPair(a, first, entry.id))
            m.choice("Split with " + Workspaces.label(a, first), () -> {
                launched();
                Workspaces.pair(a, first, entry.id);
            });
        if (Workspaces.apps(a.prefs, n).contains(entry.id))
            m.choice("Remove from workspace " + n, () -> Workspaces.forget(a.prefs, n, entry.id));
        m.choice("App info", () -> {
            try {
                apps.startAppDetailsActivity(entry.component, entry.user, null, null);
            } catch (RuntimeException ex) {
                a.toast("App details unavailable");
            }
        });
        m.show();
    }

    /**
     * The IME can leave under 100 dp in landscape. Keep the editor attached
     * while moving the web action to its right so both actions stay usable.
     */
    private final class Tray extends LinearLayout {
        final FrameLayout grip;
        final LinearLayout fields, search;
        LinearLayout caption;
        TextView webTitle;
        View globe, spacer, arrow, echoGap;

        Tray() {
            super(a);
            setOrientation(VERTICAL);
            grip = u.handle(this);
            fields = u.add(this, u.col(), FULL, FIT);
            fields.setBaselineAligned(false);
            fields.setGravity(CENTER_VERTICAL);
            search = u.add(fields, u.row(), FULL, 58);
        }

        private void size(View view, int width, int height, float weight) {
            LayoutParams lp = (LayoutParams) view.getLayoutParams();
            lp.width = width;
            lp.height = height;
            lp.weight = weight;
        }

        @Override
        protected void onMeasure(int w, int h) {
            if (web != null && web.getParent() == fields) {
                int room = MeasureSpec.getSize(h), width = MeasureSpec.getSize(w);
                boolean compact = room < u.dp(303);
                boolean inline = room < u.dp(184);
                boolean narrow = inline && width < u.dp(436);
                int head = inline ? Math.max(u.dp(40), Math.min(u.dp(48), room - u.dp(48)))
                                  : u.dp(compact ? 52 : 58);
                fields.setOrientation(inline ? HORIZONTAL : VERTICAL);
                size(search, inline ? 0 : FULL, head, inline ? 1 : 0);
                size(web, inline ? u.dp(narrow ? 76 : 182) : FULL,
                        inline ? head : u.dp(compact ? 48 : 70), 0);
                grip.setVisibility(inline ? GONE : VISIBLE);
                size(grip, FULL, u.dp(compact ? 20 : 32), 0);
                webQuery.setVisibility(compact ? GONE : VISIBLE);
                echoGap.setVisibility(compact ? GONE : VISIBLE);
                arrow.setVisibility(inline ? GONE : VISIBLE);
                globe.setVisibility(narrow ? GONE : VISIBLE);
                spacer.setVisibility(narrow ? GONE : VISIBLE);
                String title = narrow ? "Web" : "Search the web";
                if (!title.contentEquals(webTitle.getText()))
                    webTitle.setText(title);
                webTitle.setGravity(narrow ? CENTER : START | CENTER_VERTICAL);
                caption.setVisibility(room < u.dp(236) && !visible.isEmpty() ? GONE : VISIBLE);
                size(caption, FULL, u.dp(compact ? 36 : 48), 0);
            }
            super.onMeasure(w, h);
        }
    }

    int initialRows() {
        return a.prefs.contains(PINS) ? order.size() : 4;
    }

    void open() {
        load();
        Tray page = new Tray();
        FrameLayout grip = page.grip;
        grip.setOnClickListener(v -> a.closeOverlay());
        grip.setContentDescription("Dismiss apps");
        LinearLayout search = page.search;
        search.setBackground(u.shape(HIGH, 0, 30));
        u.pad(search, 4, 0);
        u.add(search, u.action(R.drawable.ic_back, "Close app tray", a::closeOverlay), 48, 48);
        input = new EditText(a);
        input.setBackground(null);
        input.setPadding(0, 0, 0, 0);
        input.setTextSize(16);
        input.setTextColor(WHITE);
        input.setHintTextColor(SUB);
        input.setHint("Search apps & web");
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setOnEditorActionListener((t, action, e) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH
                    || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER
                            && e.getAction() == KeyEvent.ACTION_DOWN)) {
                if (input == null || input.getText().toString().trim().isEmpty())
                    return true;
                if (!visible.isEmpty())
                    launch(visible.get(0));
                else if (!loading)
                    searchWeb();
                return true;
            }
            return false;
        });
        u.add(search, input, 0, FULL, 1);
        clear = u.add(search, u.action(R.drawable.ic_close, "Clear search", () -> {
            if (input != null)
                input.setText("");
        }), 48, 48);
        web = u.add(page.fields, u.row(), FULL, 70);
        u.pad(web, 12, 0);
        page.globe = u.add(web, u.icon(R.drawable.ic_web, 23, TEXT), 28, 24);
        page.spacer = u.add(web, new Space(a), 11, 1);
        LinearLayout words = u.add(web, u.col(), 0, FIT, 1);
        page.webTitle = u.add(words, u.text("Search the web", 16, WHITE, MEDIUM), FULL, 28);
        page.webTitle.setAutoSizeTextTypeUniformWithConfiguration(
                11, 16, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        page.echoGap = u.add(words, new Space(a), 1, 1);
        webQuery = u.add(words, u.text("", 14, SUB, NORMAL), FULL, FIT);
        page.arrow = u.add(web, u.icon(R.drawable.ic_arrow, 19, SUB), 19, 19);
        u.click(web, this::searchWeb);
        LinearLayout caption = page.caption = u.add(page, u.row(), FULL, 48);
        u.pad(caption, 12, 0);
        status = u.add(caption, u.cap(""), 0, FULL, 1);
        hint = u.add(caption, u.text("Hold to pin", 13, MUTED, NORMAL), FIT, FULL);
        list = new ListView(a);
        list.setDefaultFocusHighlightEnabled(false);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(true);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setSelector(new ColorDrawable(0));
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < visible.size())
                launch(visible.get(pos));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < visible.size())
                menu(visible.get(pos));
            return true;
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView x, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL)
                    a.hideKeyboard();
            }
            public void onScroll(AbsListView x, int first, int count, int total) {}
        });
        u.add(page, list, FULL, 0, 1);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter();
            }
            public void afterTextChanged(Editable s) {}
        });
        a.overlay(page, Home.APPS, false);
        filter();
    }

    void focus() {
        EditText query = input;
        if (query != null)
            query.post(() -> {
                if (query != input || a.layer != Home.APPS)
                    return;
                query.requestFocus();
                a.getSystemService(InputMethodManager.class)
                        .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
            });
    }

    private boolean inside(View v, float x, float y) {
        Rect area = new Rect();
        return v != null && v.getGlobalVisibleRect(area) && area.contains((int) x, (int) y);
    }

    boolean inInput(float x, float y) {
        return inside(input, x, y);
    }

    boolean canPull(float x, float y) {
        return list != null && (!inside(list, x, y) || !list.canScrollVertically(-1));
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() {
            return visible.size();
        }
        public Entry getItem(int p) {
            return visible.get(p);
        }
        public long getItemId(int p) {
            return getItem(p).id.hashCode();
        }
        public View getView(int p, View old, ViewGroup parent) {
            LinearLayout row = (LinearLayout) old;
            if (row == null) {
                row = u.row();
                u.pad(row, 12, 0);
                row.setLayoutParams(new AbsListView.LayoutParams(FULL, u.dp(54)));
                TextView letter = u.add(row, u.text("", 13, MUTED, MONO), 34, FULL);
                letter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                u.add(row, u.plain("", 19), 0, FULL, 1).setDuplicateParentStateEnabled(true);
                u.add(row, u.cap("Work"), FIT, FULL);
            }
            Entry e = getItem(p);
            TextView letter = (TextView) row.getChildAt(0);
            boolean alphabetic = input != null && input.length() == 0;
            letter.setVisibility(alphabetic ? View.VISIBLE : View.GONE);
            letter.setText(alphabetic && (p == 0 || !e.letter.equals(getItem(p - 1).letter))
                            ? e.letter
                            : "");
            ((TextView) row.getChildAt(1)).setText(e.name);
            row.getChildAt(2).setVisibility(e.work ? View.VISIBLE : View.GONE);
            return row;
        }
    };

    void detach() {
        if (list != null)
            list.setAdapter(null);
        input = null;
        list = null;
        clear = null;
        status = null;
        hint = null;
        web = null;
        webQuery = null;
        visible.clear();
    }

    private void launched() {
        a.closeNow();
    }

    private void launch(Entry e) {
        try {
            Workspaces.open(a, e.id);
            launched();
        } catch (RuntimeException ex) {
            a.toast("This app is unavailable");
            invalidate();
        }
    }

    private void searchWeb() {
        if (input == null)
            return;
        String query = input.getText().toString().trim();
        if (query.isEmpty())
            return;
        // No live suggestions: text leaves the launcher only on a submitted web search.
        Intent search = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query);
        Uri fallback = Uri.parse("https://www.google.com/search")
                               .buildUpon()
                               .appendQueryParameter("q", query)
                               .build();
        if (a.launch(search) || a.launch(new Intent(Intent.ACTION_VIEW, fallback)))
            launched();
        else
            a.toast("No search app or browser installed");
    }

    private void filter() {
        if (input == null)
            return;
        String raw = input.getText().toString().trim(), q = normalize(raw);
        clear.setVisibility(input.length() == 0 ? View.INVISIBLE : View.VISIBLE);
        web.setVisibility(raw.isEmpty() ? View.GONE : View.VISIBLE);
        webQuery.setText(raw);
        visible.clear();
        if (raw.isEmpty())
            visible.addAll(index);
        else if (!q.isEmpty()) {
            for (Entry e : index)
                if (e.key.startsWith(q))
                    visible.add(e);
            for (Entry e : index)
                if (!e.key.startsWith(q) && e.key.contains(q))
                    visible.add(e);
        }
        hint.setVisibility(raw.isEmpty() && !visible.isEmpty()
                                && a.getResources().getConfiguration().fontScale < 1.5f
                        ? View.VISIBLE
                        : View.GONE);
        status.setText(visible.isEmpty() ? (loading ? "Loading apps" : "No matching apps")
                                         : (raw.isEmpty() ? "All apps" : "Matching apps")
                                + "   ·   " + visible.size());
        adapter.notifyDataSetChanged();
        if (!visible.isEmpty())
            list.setSelection(0);
    }
}
