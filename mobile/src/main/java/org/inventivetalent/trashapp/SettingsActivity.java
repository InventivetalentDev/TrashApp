package org.inventivetalent.trashapp;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;
import androidx.preference.SwitchPreference;
import androidx.preference.TwoStatePreference;

import com.google.android.material.snackbar.Snackbar;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.UserMessagingPlatform;
import com.google.firebase.crashlytics.FirebaseCrashlytics;

import org.inventivetalent.trashapp.common.Util;
import org.inventivetalent.trashapp.ui.main.MapFragment;

public class SettingsActivity extends AppCompatActivity implements PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		Util.applyTheme(this);

		setContentView(R.layout.settings_activity);
		SystemBarInsets.padContent(this);
		getSupportFragmentManager()
				.beginTransaction()
				.replace(R.id.settings, new SettingsFragment())
				.commit();
		ActionBar actionBar = getSupportActionBar();
		if (actionBar != null) {
			actionBar.setDisplayHomeAsUpEnabled(true);
		}
	}

	@Override
	public boolean onPreferenceStartFragment(PreferenceFragmentCompat caller, Preference pref) {
		return false;
	}

	public static class SettingsFragment extends PreferenceFragmentCompat {

		@Override
		public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
			super.onCreateOptionsMenu(menu, inflater);
		}

		@Override
		public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
			setPreferencesFromResource(R.xml.root_preferences, rootKey);
			setHasOptionsMenu(false);

			Preference aboutPreference = findPreference("dummy_about");
			if (aboutPreference != null) {
				aboutPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						showAbout();
						return true;
					}
				});
			}

			Preference osmPreference = findPreference("dummy_osm_info");
			if (osmPreference != null) {
				osmPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						openWebView("file:///android_asset/about_osm_info.html");
						return true;
					}
				});
			}

			final Preference clearCachePreference = findPreference("dummy_clear_cache");
			if (clearCachePreference != null) {
				clearCachePreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						new AlertDialog.Builder(getActivity())
								.setTitle(R.string.dialog_clear_cache_title)
								.setMessage(R.string.dialog_clear_cache_message)
								.setIcon(android.R.drawable.ic_dialog_alert)
								.setPositiveButton(android.R.string.yes, new DialogInterface.OnClickListener() {
									@Override
									public void onClick(DialogInterface dialog, int which) {
										AsyncTask.execute(new Runnable() {
											@Override
											public void run() {
												Log.i("SettingsActivity", "ClearCache positive onClick");

												TabActivity.instance.appDatabase.trashcanDao().deleteAll();
												//												Toast.makeText(getContext(), "Trashcan cache cleared", Toast.LENGTH_SHORT).show();
												Snackbar.make(getView(), "Trashcan cache cleared", Snackbar.LENGTH_SHORT).show();
											}
										});
									}
								}).setNegativeButton(android.R.string.no, null)
								.show();

						return true;
					}
				});
			}

			final Preference reportIssuePreference = findPreference("dummy_report_issue");
			if (reportIssuePreference != null) {
				reportIssuePreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						String issueUri = null;
						try {
							issueUri = Util.createPrefilledIssueUri(getActivity().getPackageManager().getPackageInfo(getActivity().getPackageName(), 0));
						} catch (PackageManager.NameNotFoundException e) {
							e.printStackTrace();
							issueUri = "https://github.com/InventivetalentDev/TrashApp/issues/new";
						}

						Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(issueUri));
						try {
							startActivity(browserIntent);
						} catch (Throwable throwable) {
							// No browser available, or the target refused to start (SecurityException)
							Log.w("SettingsActivity", "Failed to open issue URL", throwable);
							View view = getView();
							if (view != null) {
								Snackbar.make(view, R.string.err_no_browser, Snackbar.LENGTH_LONG).show();
							}
						}

						return true;
					}
				});
			}

			final SwitchPreference crashReportsPreference = findPreference("crash_reports");
			if (crashReportsPreference != null) {
				crashReportsPreference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
					@Override
					public boolean onPreferenceChange(Preference preference, Object newValue) {
						boolean enabled = (Boolean) newValue;
						if (enabled) {
							// Only send crashes that happen after the user turned this on
							FirebaseCrashlytics.getInstance().deleteUnsentReports();
						}
						// Crashlytics remembers this value across app launches
						FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(enabled);
						return true;
					}
				});
			}

			final Preference adPrivacyPreference = findPreference("dummy_ad_privacy");
			if (adPrivacyPreference != null) {
				adPrivacyPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						UserMessagingPlatform.showPrivacyOptionsForm(getActivity(), formError -> {
							if (formError != null) {
								Log.w("SettingsActivity", "Failed to show ad privacy options: " + formError.getMessage());
							}
						});
						return true;
					}
				});
			}

			final SwitchPreference nightModePreference = findPreference("night_mode");
			if (nightModePreference != null) {
				nightModePreference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
					@Override
					public boolean onPreferenceChange(Preference preference, Object newValue) {
						boolean nightMode = Boolean.valueOf(String.valueOf(newValue));
						SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(TabActivity.instance);
						sharedPreferences.edit().putBoolean("night_mode", nightMode).apply();
						if (MapFragment.instance != null) {
							MapFragment.instance.setNightMode(nightMode);
						}
						return true;
					}
				});
			}

			final Preference unlockThemesPreference = findPreference("dummy_unlock_themes");
			if (unlockThemesPreference != null) {
				unlockThemesPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						getActivity().recreate();
						return true;
					}
				});
			}

			final ListPreference themePreference = findPreference("app_theme");
			if (themePreference != null) {
				themePreference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
					@Override
					public boolean onPreferenceChange(Preference preference, Object newValue) {
						getActivity().recreate();
						return true;
					}
				});
			}
		}

		@Override
		public void onResume() {
			super.onResume();

			Preference adPrivacyPreference = findPreference("dummy_ad_privacy");
			if (adPrivacyPreference != null) {
				adPrivacyPreference.setVisible(UserMessagingPlatform.getConsentInformation(getActivity()).getPrivacyOptionsRequirementStatus()
						== ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED);
			}
		}

		void showAbout() {
			Intent settingsIntent = new Intent(getActivity(), AboutActivity.class);
			startActivity(settingsIntent);
		}

		void openWebView(String uri) {
			Intent intent = new Intent(getActivity(), HtmlActivity.class);
			intent.setAction(Intent.ACTION_VIEW);
			intent.putExtra("uri", uri);
			startActivity(intent);
		}
	}

	public static class FilterSettingsFragment extends PreferenceFragmentCompat {
		@Override
		public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
			setPreferencesFromResource(R.xml.filter_preferences, rootKey);
			setHasOptionsMenu(true);
		}

		@Override
		public void onCreateOptionsMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
			Log.i("SettingsActivity", "Filters onCreateOptionsMenu");
			inflater.inflate(R.menu.filters_menu, menu);
		}

		void selectAll() {
			Log.i("SettingsActivity", "Filters selectAll");
			setAll(getPreferenceScreen(), true);
		}

		void selectNone() {
			Log.i("SettingsActivity", "Filters selectNone");
			setAll(getPreferenceScreen(), false);
		}

		void setAll(Preference pref, boolean checked) {
			if (pref instanceof PreferenceCategory || pref instanceof PreferenceScreen) {
				for (int i = 0; i < ((PreferenceGroup) pref).getPreferenceCount(); i++) {
					setAll(((PreferenceGroup) pref).getPreference(i), checked);
				}
			} else if (pref instanceof TwoStatePreference) {
				((TwoStatePreference) pref).setChecked(checked);
			} else {
				Log.w("SettingsActivity", "Filters " + pref + " is not a two-state");
			}
		}

		@Override
		public boolean onOptionsItemSelected(@NonNull MenuItem item) {
			Log.i("SettingsActivity", "Filters onOptionsItemSelected");
			switch (item.getItemId()) {
				case R.id.select_all:
					selectAll();
					return true;
				case R.id.select_none:
					selectNone();
					return true;
			}
			return super.onOptionsItemSelected(item);
		}
	}

}