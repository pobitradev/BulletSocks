package net.typeblog.socks;

import android.app.Fragment;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.ProxyParser;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * IP Details tab (mod8; mod9 exit-IP fix): a fully native screen — no
 * WebView, no landing page. The field is prefilled with the current
 * profile's FULL proxy string, and the app asks ProxyPulse's existing
 * backend (POST /api/check, the same call the web checker's single
 * mode makes) to check it. For a proxy, the backend connects THROUGH
 * the proxy and reports the exit IP it actually exits from, with that
 * IP's fraud score / geo / ISP / detection — a proxy's host and its
 * exit IP are not the same thing, and the exit IP is the headline of
 * the result. A bare IPv4 is still checked directly. Scamalytics
 * stays server-side: no API key or credential of any kind ships in
 * this app.
 *
 * Only fields actually present in the API response are rendered — the
 * row list is built from the JSON, never padded with invented data.
 * The app is excluded from its own VPN tunnel, so the request to
 * ProxyPulse goes direct; the proxy connection itself is made by the
 * ProxyPulse backend. Works with the VPN on or off.
 */
public class IpDetailsFragment extends Fragment {
    private static final String API_URL = "https://proxypulse-alpha.vercel.app/api/check";

    private ProfileManager mManager;
    private EditText mInput;
    private TextView mCheckBtn, mError, mScore, mScoreSrc, mScoreRisk;
    private View mLoading, mResultCard;
    private LinearLayout mRows;

    /** The last value we prefilled; if the field still holds it, a
     *  profile switch may refresh it — a user-edited value is kept. */
    private String mPrefill;
    private boolean mBusy;
    private final List<String[]> mSummary = new ArrayList<>();
    private final Handler mUi = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mManager = new ProfileManager(getActivity().getApplicationContext());
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_ipdetails, container, false);
        mInput = root.findViewById(R.id.ipd_input);
        mCheckBtn = root.findViewById(R.id.ipd_check_btn);
        mError = root.findViewById(R.id.ipd_error);
        mLoading = root.findViewById(R.id.ipd_loading);
        mResultCard = root.findViewById(R.id.ipd_result_card);
        mScore = root.findViewById(R.id.ipd_score);
        mScoreSrc = root.findViewById(R.id.ipd_score_src);
        mScoreRisk = root.findViewById(R.id.ipd_score_risk);
        mRows = root.findViewById(R.id.ipd_rows);

        mCheckBtn.setOnClickListener(v -> doCheck());
        root.findViewById(R.id.ipd_copy_all).setOnClickListener(v -> copyAll());
        prefill(true);
        return root;
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) {
            prefill(false);
        }
    }

    private void prefill(boolean force) {
        if (mInput == null) {
            return;
        }
        String proxy = profileProxyString();
        if (proxy == null) {
            return;
        }
        String current = mInput.getText().toString();
        if (force || current.isEmpty() || current.equals(mPrefill)) {
            mInput.setText(proxy);
            mInput.setSelection(mInput.getText().length());
            mPrefill = proxy;
        }
    }

    /** The current profile as a full proxy string — host:port, plus
     *  :user:pass when auth is on — the plain format ProxyParser and
     *  ProxyPulse both use. This (not the bare host) is what gets
     *  checked, so the backend can connect through the proxy and
     *  report the exit IP it really uses. */
    private String profileProxyString() {
        Profile p = mManager.getDefault();
        String server = p.getServer();
        if (server == null || server.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder(server).append(':').append(p.getPort());
        if (p.isUserPw()) {
            String user = p.getUsername();
            String pass = p.getPassword();
            sb.append(':').append(user == null ? "" : user)
                    .append(':').append(pass == null ? "" : pass);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ check

    private void doCheck() {
        if (mBusy) {
            return;
        }
        final String query = mInput.getText().toString().trim();
        // Two accepted inputs: a bare IPv4 (the backend checks it
        // directly) or a full proxy string in any format ProxyParser
        // understands (the backend connects THROUGH it and reports its
        // exit IP). Anything else is rejected locally with a clear
        // message and never sent.
        if (!isValidIpv4(query) && ProxyParser.parse(query) == null) {
            showError(getString(R.string.ipd_invalid_ip));
            return;
        }
        mBusy = true;
        // The busy state is green_btn's own disabled state
        // (v1.15: neutral pp_inner fill replaced the old
        // setAlpha(0.55f) fake; v1.16: the whole primary treatment
        // is surface + green-tint border + green text, and the
        // disabled state additionally mutes the label via the
        // primary_btn_text selector — still no alpha hacks).
        mCheckBtn.setEnabled(false);
        mError.setVisibility(View.GONE);
        mResultCard.setVisibility(View.GONE);
        mLoading.setVisibility(View.VISIBLE);

        new Thread(() -> {
            String body = null;
            Exception failure = null;
            HttpURLConnection conn = null;
            try {
                JSONObject req = new JSONObject();
                req.put("proxy", query);
                req.put("mode", "single");
                conn = (HttpURLConnection) new URL(API_URL).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                byte[] payload = req.toString().getBytes(StandardCharsets.UTF_8);
                OutputStream os = conn.getOutputStream();
                os.write(payload);
                os.close();
                int code = conn.getResponseCode();
                InputStream is = code >= 200 && code < 300
                        ? conn.getInputStream() : conn.getErrorStream();
                if (is == null) {
                    throw new java.io.IOException("HTTP " + code);
                }
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
                br.close();
                if (code < 200 || code >= 300) {
                    throw new java.io.IOException("HTTP " + code);
                }
                body = sb.toString();
            } catch (Exception e) {
                failure = e;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            final String respBody = body;
            final Exception err = failure;
            mUi.post(() -> onResult(respBody, err));
        }).start();
    }

    private void onResult(String body, Exception failure) {
        mBusy = false;
        if (getActivity() == null) {
            return;
        }
        mCheckBtn.setEnabled(true);
        mLoading.setVisibility(View.GONE);

        if (failure != null || body == null) {
            showError(getString(R.string.ipd_error_network));
            return;
        }
        JSONObject o;
        try {
            o = new JSONObject(body);
        } catch (Exception e) {
            showError(getString(R.string.ipd_error_network));
            return;
        }
        if (!o.optBoolean("ok", false)) {
            String msg = o.optString("error", "");
            showError(msg.isEmpty() ? getString(R.string.ipd_error_api) : msg);
            return;
        }
        render(o);
    }

    private void showError(String msg) {
        mResultCard.setVisibility(View.GONE);
        mLoading.setVisibility(View.GONE);
        mError.setText(msg);
        mError.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------ render

    private void render(JSONObject o) {
        mSummary.clear();
        mRows.removeAllViews();

        // Fraud score hero — the headline number, in the same colour
        // language as the ProxyPulse web checker.
        Integer score = intOrNull(o, "score");
        if (score != null) {
            mScore.setText(String.valueOf(score));
            mScore.setTextColor(scoreColor(getResources(), score));
            String src = str(o, "scoreSource");
            mScoreSrc.setText(src != null
                    ? getString(R.string.ipd_score_source, src) : "");
            String risk = str(o, "scoreRisk");
            mScoreRisk.setText(risk != null ? capitalize(risk) + " risk" : "");
            mScoreRisk.setTextColor(scoreColor(getResources(), score));
            mSummary.add(new String[]{getString(R.string.ipd_fraud_score),
                    score + (risk != null ? " (" + risk + ")" : "")});
        } else {
            mScore.setText("—");
            mScore.setTextColor(getResources().getColor(R.color.pp_muted));
            mScoreSrc.setText("");
            mScoreRisk.setText("");
        }

        Integer overall = intOrNull(o, "overallScore");
        if (overall != null) {
            StringBuilder v = new StringBuilder(String.valueOf(overall));
            String verdict = str(o, "verdict");
            String group = str(o, "group");
            if (verdict != null) v.append(" · ").append(verdict);
            if (group != null) v.append(" · ").append(group);
            addRow(R.string.ipd_overall_score, v.toString(), false);
        }

        String exitIp = str(o, "exitIp");
        addRow(R.string.ipd_ip, exitIp, true);
        addRow(R.string.ipd_country, joinLoc(str(o, "country"), str(o, "countryCode")), true);
        addRow(R.string.ipd_city, str(o, "city"), true);
        addRow(R.string.ipd_region, str(o, "region"), true);
        String isp = str(o, "isp");
        if (isp == null) isp = str(o, "ipApiIsp");
        addRow(R.string.ipd_isp, isp, true);
        String org = str(o, "ispOrg");
        if (org == null) org = str(o, "ipApiOrg");
        addRow(R.string.ipd_org, org, true);
        String asn = str(o, "asn");
        if (asn == null) asn = str(o, "ipApiAs");
        addRow(R.string.ipd_asn, asn, false);
        addRow(R.string.ipd_conn_type, str(o, "connClass"), false);
        addRow(R.string.ipd_reverse_dns, str(o, "reverseDns"), true);
        addRow(R.string.ipd_timezone, str(o, "timezone"), false);

        // Detection flags: 1 = detected, 0 = not detected, -1 = no data
        // (row omitted). The whole block is skipped when no provider
        // returned any detection data.
        JSONObject det = o.optJSONObject("detection");
        if (det != null) {
            List<String[]> flags = new ArrayList<>();
            collectFlag(flags, det, "vpn", R.string.ipd_vpn);
            collectFlag(flags, det, "proxy", R.string.ipd_proxy);
            collectFlag(flags, det, "tor", R.string.ipd_tor);
            collectFlag(flags, det, "datacenter", R.string.ipd_datacenter);
            collectFlag(flags, det, "resproxy", R.string.ipd_resproxy);
            collectFlag(flags, det, "icloud", R.string.ipd_icloud);
            if (!flags.isEmpty()) {
                TextView header = new TextView(getActivity());
                header.setText(getString(R.string.ipd_detection));
                header.setTextColor(getResources().getColor(R.color.pp_muted));
                header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                header.setTypeface(null, android.graphics.Typeface.BOLD);
                header.setLetterSpacing(0.12f);
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hlp.topMargin = dp(20);
                hlp.bottomMargin = dp(2);
                header.setLayoutParams(hlp);
                mRows.addView(header);
                for (String[] f : flags) {
                    addRowRaw(f[0], f[1], false);
                }
            }
        }

        mError.setVisibility(View.GONE);
        mResultCard.setVisibility(View.VISIBLE);
    }

    private void collectFlag(List<String[]> out, JSONObject det, String key, int labelRes) {
        if (!det.has(key) || det.isNull(key)) {
            return;
        }
        int v = det.optInt(key, -1);
        if (v == 1) {
            out.add(new String[]{getString(labelRes), getString(R.string.ipd_detected)});
        } else if (v == 0) {
            out.add(new String[]{getString(labelRes), getString(R.string.ipd_not_detected)});
        }
    }

    private void addRow(int labelRes, String value, boolean copyable) {
        if (value == null || value.isEmpty()) {
            return;
        }
        addRowRaw(getString(labelRes), value, copyable);
    }

    private void addRowRaw(String label, final String value, boolean copyable) {
        LinearLayout block = new LinearLayout(getActivity());
        block.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        block.setLayoutParams(blp);

        TextView lab = new TextView(getActivity());
        lab.setText(label);
        lab.setTextColor(getResources().getColor(R.color.pp_muted));
        lab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        lab.setTypeface(null, android.graphics.Typeface.BOLD);
        lab.setLetterSpacing(0.12f);
        lab.setAllCaps(true);
        block.addView(lab);

        if (copyable) {
            LinearLayout line = new LinearLayout(getActivity());
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView val = valueView(value);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            val.setLayoutParams(vlp);
            line.addView(val);
            TextView copy = new TextView(getActivity());
            copy.setText(getString(android.R.string.copy));
            copy.setTextColor(getResources().getColor(R.color.pp_brand_text));
            copy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            copy.setTypeface(null, android.graphics.Typeface.BOLD);
            copy.setPadding(dp(10), dp(4), 0, dp(4));
            line.addView(copy);
            line.setOnClickListener(v -> copyText(value));
            block.addView(line);
        } else {
            block.addView(valueView(value));
        }
        mRows.addView(block);
        mSummary.add(new String[]{label, value});
    }

    private TextView valueView(String value) {
        TextView val = new TextView(getActivity());
        val.setText(value);
        val.setTextColor(getResources().getColor(R.color.pp_text));
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        val.setLayoutParams(lp);
        return val;
    }

    // ------------------------------------------------------------ copy

    private void copyText(String text) {
        ClipboardManager cm = (ClipboardManager) getActivity()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("BulletSocks", text));
            Toast.makeText(getActivity(), R.string.ipd_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void copyAll() {
        if (mSummary.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String[] pair : mSummary) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(pair[0]).append(": ").append(pair[1]);
        }
        copyText(sb.toString());
    }

    // ------------------------------------------------------------ helpers

    /** Same thresholds as the ProxyPulse web checker's score colours;
     *  v1.11: the hues are the site's Astryx status tokens, resolved
     *  per Day/Night theme. */
    private static int scoreColor(android.content.res.Resources res, int score) {
        if (score <= 10) return res.getColor(R.color.pp_pos);
        if (score <= 30) return res.getColor(R.color.pp_low);
        if (score <= 60) return res.getColor(R.color.pp_amber);
        return res.getColor(R.color.pp_red);
    }

    private static String str(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) {
            return null;
        }
        String v = o.optString(key, "");
        return v.isEmpty() ? null : v;
    }

    private static Integer intOrNull(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) {
            return null;
        }
        Object v = o.opt(key);
        return v instanceof Number ? ((Number) v).intValue() : null;
    }

    private static String joinLoc(String country, String code) {
        if (country == null) return code;
        return code != null ? country + " (" + code + ")" : country;
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Strict dotted-quad check for the bare-IP branch — anything that
     *  is not a bare IPv4 must instead parse as a proxy via
     *  ProxyParser before it is sent (see doCheck). */
    static boolean isValidIpv4(String s) {
        if (TextUtils.isEmpty(s)) {
            return false;
        }
        String[] parts = s.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String p : parts) {
            if (p.isEmpty() || p.length() > 3) {
                return false;
            }
            for (int i = 0; i < p.length(); i++) {
                if (!Character.isDigit(p.charAt(i))) {
                    return false;
                }
            }
            int v;
            try {
                v = Integer.parseInt(p);
            } catch (NumberFormatException e) {
                return false;
            }
            if (v < 0 || v > 255) {
                return false;
            }
        }
        return true;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
