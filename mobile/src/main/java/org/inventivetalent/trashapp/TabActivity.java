package org.inventivetalent.trashapp;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.lifecycle.ViewModelProviders;
import androidx.preference.PreferenceManager;
import androidx.room.Room;

import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.tabs.TabLayout;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import org.inventivetalent.trashapp.common.Constants;
import org.inventivetalent.trashapp.common.DbTrashcanQueryTask;
import org.inventivetalent.trashapp.common.LatLon;
import org.inventivetalent.trashapp.common.OverpassBoundingBox;
import org.inventivetalent.trashapp.common.RotationBuffer;
import org.inventivetalent.trashapp.common.TrashCanFinderTask;
import org.inventivetalent.trashapp.common.TrashCanResultHandler;
import org.inventivetalent.trashapp.common.TrashcanQuery;
import org.inventivetalent.trashapp.common.TrashcanUpdater;
import org.inventivetalent.trashapp.common.Util;
import org.inventivetalent.trashapp.common.db.AppDatabase;
import org.inventivetalent.trashapp.common.db.Migrations;
import org.inventivetalent.trashapp.ui.main.PageViewModel;
import org.inventivetalent.trashapp.ui.main.SectionsPagerAdapter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.inventivetalent.trashapp.common.Constants.DEFAULT_SEARCH_RADIUS;
import static org.inventivetalent.trashapp.common.Constants.MAX_SEARCH_RADIUS;
import static org.inventivetalent.trashapp.common.Constants.ONE_METER_DEG;
import static org.inventivetalent.trashapp.common.Constants.REQUEST_LOCATION_PERMS_CODE;
import static org.inventivetalent.trashapp.common.Constants.SEARCH_STEP;
import static org.inventivetalent.trashapp.common.OverpassResponse.elementsSortedByDistanceFrom;

public class TabActivity extends AppCompatActivity implements TrashCanResultHandler, TrashcanUpdater {

	protected static TabActivity instance;

	private SharedPreferences sharedPreferences;
	private boolean           debug;

	private       LocationManager  mLocationManager;
	public static Location         lastKnownLocation;
	public static Location         searchCenter;
	public static GeomagneticField geoField;

	private       SensorManager mSensorManager;
	private       float[]       mGravity          = new float[3];
	private       boolean       gravitySet;
	private       float[]       mGeomagnetic      = new float[3];
	private       boolean       magneticSet;
	public static float[]       lastKnownRotation = new float[3];

	public long lastUpdateStart = 0;
	public long lastLiveUpdateTime = 0;

	public static RotationBuffer rotationBuffer = new RotationBuffer();

	boolean initialSearchCompleted = false;
	public static List<LatLon> nearbyTrashCans = new ArrayList<>();
	public static LatLon       closestTrashCan;

	private   int         searchItaration = 0;
	protected AppDatabase appDatabase;

	private CustomViewPager viewPager;

	private       FusedLocationProviderClient fusedLocationProviderClient;
	private       LocationRequest             locationRequest   = new LocationRequest()
			.setInterval(Constants.LOCATION_INTERVAL)
			.setFastestInterval(Constants.LOCATION_INTERVAL_MIN)
			.setPriority(LocationRequest.PRIORITY_HIGH_ACCURACY);
	private final LocationListener            mLocationListener = new LocationListener() {
		@Override
		public void onLocationChanged(final Location location) {
			Log.i("TrashApp", "onLocationChanged");
			Log.i("TrashApp", location.toString());

			setLastKnownLocation(location);
		}

		@Override
		public void onStatusChanged(String provider, int status, Bundle extras) {
		}

		@Override
		public void onProviderEnabled(String provider) {
		}

		@Override
		public void onProviderDisabled(String provider) {
		}
	};
	private final LocationCallback            locationCallback  = new LocationCallback() {
		@Override
		public void onLocationResult(LocationResult locationResult) {
			if (locationResult == null) {
				return;
			}

			Log.i("TrashApp", "onLocationResult");
			Log.i("TrashApp", locationResult.toString());

			setLastKnownLocation(locationResult.getLastLocation());
		}
	};
	private final SensorEventListener         mSensorListener   = new SensorEventListener() {
		@Override
		public void onSensorChanged(SensorEvent event) {
			if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
				System.arraycopy(event.values, 0, mGravity, 0, event.values.length);
				gravitySet = true;
			}
			if (event.sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) {
				System.arraycopy(event.values, 0, mGeomagnetic, 0, event.values.length);
				magneticSet = true;
			}

			if (gravitySet && magneticSet) {
				float[] r = new float[9];
				float[] i = new float[9];

				if (SensorManager.getRotationMatrix(r, i, mGravity, mGeomagnetic)) {
					SensorManager.getOrientation(r, lastKnownRotation);
					rotationBuffer.add(lastKnownRotation[0]);

					ViewModelProviders.of(TabActivity.this).get(PageViewModel.class).mRotation.setValue(lastKnownRotation[0]);
				}
			}
		}

		@Override
		public void onAccuracyChanged(Sensor sensor, int accuracy) {
		}
	};

	public TabActivity() {
		instance = this;
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		instance = this;

		sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
		//		for (Map.Entry<String, ?> entry : sharedPreferences.getAll().entrySet()) {
		//			System.out.println(entry.getKey() + ": " + entry.getValue() + " (" + entry.getValue().getClass() + ")");
		//		}
		debug = Util.getBoolean(sharedPreferences, "enable_debug", false);

		try {
			PackageInfo packageInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
			if (packageInfo != null) {
				Util.APP_VERSION_ID = packageInfo.versionCode;
				Util.APP_VERSION_NAME = packageInfo.versionName;
			}
		} catch (Throwable throwable) {
			Log.w("TabActivity", "Failed to init app version in Util", throwable);
		}

		Util.applyTheme(this, sharedPreferences);

		setContentView(R.layout.activity_tab);
		SectionsPagerAdapter sectionsPagerAdapter = new SectionsPagerAdapter(this, getSupportFragmentManager());
		viewPager = findViewById(R.id.view_pager);
		viewPager.setAdapter(sectionsPagerAdapter);
		SystemBarInsets.pad(findViewById(R.id.app_bar), true, false);
		SystemBarInsets.pad(viewPager, false, true);
		TabLayout tabs = findViewById(R.id.tabs);
		tabs.setupWithViewPager(viewPager);

		ActionBar actionBar = getSupportActionBar();
		if (actionBar != null) {
			actionBar.hide();
		}

		Intent intent = getIntent();
		if (intent != null) {
			Log.i("TrashApp", intent.toString());
			Log.i("TrashApp", intent.getAction());
			Uri data = intent.getData();
			Log.i("TrashApp", data != null ? data.toString() : "n/a");
		}

		requestAdConsent();

		appDatabase = Room
				.databaseBuilder(getApplicationContext(), AppDatabase.class, "trashapp")
				.addMigrations(Migrations.MIGRATION_1_2)
				.fallbackToDestructiveMigration()
				.build();

		//		FloatingActionButton fab = findViewById(R.id.fab);
		//
		//		fab.setOnClickListener(new View.OnClickListener() {
		//			@Override
		//			public void onClick(View view) {
		//				Snackbar.make(view, "Replace with your own action", Snackbar.LENGTH_LONG)
		//						.setAction("Action", null).show();
		//			}
		//		});
		Util.showDebugDBAddressLogToast(this);

		// ATTENTION: This was auto-generated to handle app links.
		Intent appLinkIntent = getIntent();
		String appLinkAction = appLinkIntent.getAction();
		Uri appLinkData = appLinkIntent.getData();
		if (Intent.ACTION_VIEW.equals(appLinkAction) && appLinkData != null) {
			String tabPath = appLinkData.getLastPathSegment();
			if (tabPath != null) {
				switch (tabPath) {
					case "map":
						viewPager.setCurrentItem(1);
						break;
					case "compass":
					default:
						viewPager.setCurrentItem(0);
						break;
				}
			}
		}

		// Monitor launch times and interval from installation
		//		RateThisApp.onCreate(this);
		// If the condition is satisfied, "Rate this app" dialog will be shown
		//		RateThisApp.showRateDialogIfNeeded(this);
	}

	/**
	 * Asks for ad consent where it is required, and starts ads as soon as they are allowed
	 */
	private void requestAdConsent() {
		ConsentInformation consentInformation = UserMessagingPlatform.getConsentInformation(this);
		consentInformation.requestConsentInfoUpdate(this, new ConsentRequestParameters.Builder().build(),
				() -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, formError -> {
					if (formError != null) {
						Log.w("TabActivity", "Failed to show ad consent form: " + formError.getMessage());
					}
					startAdsIfAllowed(consentInformation);
				}),
				requestError -> {
					Log.w("TabActivity", "Failed to update ad consent: " + requestError.getMessage());
					startAdsIfAllowed(consentInformation);
				});

		// The user may have already made a choice in an earlier session
		startAdsIfAllowed(consentInformation);
	}

	private void startAdsIfAllowed(ConsentInformation consentInformation) {
		PageViewModel viewModel = ViewModelProviders.of(this).get(PageViewModel.class);
		// canRequestAds() is also true when the AdMob consent message is missing or misconfigured,
		// so also require a consent status that Google has actually determined
		int consentStatus = consentInformation.getConsentStatus();
		boolean consentDetermined = consentStatus == ConsentInformation.ConsentStatus.OBTAINED
				|| consentStatus == ConsentInformation.ConsentStatus.NOT_REQUIRED;
		if (Boolean.TRUE.equals(viewModel.mAdsAllowed.getValue()) || !consentDetermined || !consentInformation.canRequestAds()) {
			return;
		}
		MobileAds.initialize(this);
		viewModel.mAdsAllowed.setValue(true);
	}

	@Override
	protected void onResume() {
		super.onResume();

		Log.i("TabActivity", "onResume");
		instance = this;

		mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
		if (mSensorManager == null) {
			Toast.makeText(this, "Your device doesn't support sensors", Toast.LENGTH_LONG).show();
			exitApp();
			return;
		}
		Sensor magneticSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
		Sensor accelerometer = mSensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
		mSensorManager.registerListener(mSensorListener, magneticSensor, SensorManager.SENSOR_DELAY_NORMAL);
		mSensorManager.registerListener(mSensorListener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);

		mLocationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
		fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(this);
		if (requestLocationUpdates(true)) {
			lookForTrashCans();
		}
	}

	@Override
	protected void onPause() {
		super.onPause();

		if (mSensorManager != null) { mSensorManager.unregisterListener(mSensorListener); }
		//		if (mLocationManager != null) { mLocationManager.removeUpdates(mLocationListener); }
		if (fusedLocationProviderClient != null) { fusedLocationProviderClient.removeLocationUpdates(locationCallback); }
	}

	@Override
	protected void onDestroy() {
		instance = null;
		super.onDestroy();
	}

	void setLastKnownLocation(Location location) {
		if (location != null) {
			geoField = new GeomagneticField(
					(float) location.getLatitude(),
					(float) location.getLongitude(),
					(float) location.getAltitude(),
					System.currentTimeMillis()
			);
			lastKnownLocation = location;

			if (searchCenter == null || !sharedPreferences.getBoolean("moving_search", false) || searchCenter.distanceTo(lastKnownLocation) > 1) {
				searchCenter = lastKnownLocation;
			}

			ViewModelProviders.of(this).get(PageViewModel.class).mLocation.setValue(location);

			if (!initialSearchCompleted) {
				lookForTrashCans();
			}
			updateClosestTrashcan(nearbyTrashCans);
		}
	}

	boolean requestLocationUpdates(boolean ask) {
		if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
			Log.i("TrashApp", "Location permissions not granted");
			if (ask) {
				Log.i("TrashApp", "Requesting location permissions");
				ActivityCompat.requestPermissions(this, new String[] {
						Manifest.permission.ACCESS_FINE_LOCATION,
						Manifest.permission.ACCESS_COARSE_LOCATION }, REQUEST_LOCATION_PERMS_CODE);
				return false;
			}
			Log.i("TrashApp", "Location permissions not granted and can't ask - exiting!");

			Toast.makeText(this, "This app requires location permissions", Toast.LENGTH_LONG).show();
			exitApp();
			return false;
		}

		Log.i("TrashApp", "Location permissions granted!");
		// has permission, request!

		// These are normally initialized in onResume(), but onRequestPermissionsResult()
		// can run before that, so make sure they exist before using them.
		if (fusedLocationProviderClient == null) {
			fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(this);
		}
		if (mLocationManager == null) {
			mLocationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
		}
		if (mLocationManager == null) {
			Log.w("TrashApp", "LocationManager unavailable");
			return false;
		}

		fusedLocationProviderClient.requestLocationUpdates(locationRequest, locationCallback, null/*Looper*/);

		//		//TODO: use google play services for location updates
		//		mLocationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, LOCATION_REFRESH_TIME,
		//				LOCATION_REFRESH_DISTANCE, mLocationListener);
		//		mLocationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, LOCATION_REFRESH_TIME,
		//				LOCATION_REFRESH_DISTANCE, mLocationListener);

		Log.i("TrashApp", "Trying to get last known location from providers");
		Location location = mLocationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
		if (location == null) {
			location = mLocationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
		} else {
			Log.i("TrashApp", "got last known location from gps provider");
		}
		if (location == null) {
			location = mLocationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER);
		} else {
			Log.i("TrashApp", "got last known location from network provider");
		}
		setLastKnownLocation(location);
		Log.i("TrashApp", lastKnownLocation != null ? lastKnownLocation.toString() : "n/a");

		mLocationManager.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, mLocationListener, null);

		return true;
	}

	@Override
	public void lookForTrashCans() {
		if (searchCenter == null) {
			if (lastKnownLocation != null) {
				searchCenter = lastKnownLocation;
			} else {
				return;
			}
		}

		if (lastUpdateStart != 0 && System.currentTimeMillis() - lastUpdateStart < 5000) {
			return;
		}
		lastUpdateStart = System.currentTimeMillis();

		Log.i("TrashApp", "Looking for trash cans");
		Toast.makeText(this, R.string.searching, Toast.LENGTH_SHORT).show();

		double searchRadius = Util.getInt(sharedPreferences, "search_radius_start", DEFAULT_SEARCH_RADIUS) + SEARCH_STEP * searchItaration;// meters
		double searchRadiusDeg = searchRadius * ONE_METER_DEG;

		Log.i("TrashApp", "Radius: " + (searchRadius / 1000) + "km / " + searchRadius + "m / " + searchRadiusDeg + "deg");

		double lat = searchCenter.getLatitude();
		double lon = searchCenter.getLongitude();

		OverpassBoundingBox boundingBox = new OverpassBoundingBox(lat - searchRadiusDeg, lon - searchRadiusDeg, lat + searchRadiusDeg, lon + searchRadiusDeg);
		List<String> types = Util.createFilterFromPreferences(sharedPreferences);
		if (types.isEmpty()) {
			Toast.makeText(this, R.string.warn_empty_filter, Toast.LENGTH_SHORT).show();
		}
		Log.i("TrashApp", boundingBox.toCoordString());
		TrashcanQuery query = new TrashcanQuery(boundingBox, types);

		//TODO: make this more efficient, i.e. don't run both
		new DbTrashcanQueryTask(this).execute(query);

		if (System.currentTimeMillis() - lastLiveUpdateTime > 10000) {
			new TrashCanFinderTask(this, this).execute(query);
			lastLiveUpdateTime = System.currentTimeMillis();
		}
	}

	@Override
	public AppDatabase getDatabase() {
		return appDatabase;
	}

	@Override
	public void handleTrashCanLocations(List<? extends LatLon> elements, boolean isCached) {
		Log.i("TrashApp", "Got trashcan locations (cached: " + isCached + ")");
		if (debug) {
			Toast.makeText(this, "Got " + elements.size() + " locations, c: " + isCached, Toast.LENGTH_SHORT).show();
		}

		initialSearchCompleted = true;

		//		elements = convertElementsToPoints(elements);
		Log.i("TrashApp", elements.toString());

		if (elements.isEmpty()) {
			if (!isCached && Util.getInt(sharedPreferences, "search_radius_start", DEFAULT_SEARCH_RADIUS) + SEARCH_STEP * searchItaration < Util.getInt(sharedPreferences, "search_radius_max", MAX_SEARCH_RADIUS)) {
				// still below max radius, keep looking
				searchItaration++;
				lookForTrashCans();
			} else {
				// reset
				searchItaration = 0;

				if (!isCached) {
					Toast.makeText(this, R.string.err_no_trashcans, Toast.LENGTH_LONG).show();
				}
			}
		} else if (!isCached) {
			Util.insertTrashcanResult(appDatabase, elements);
			List<String> filter = Util.createFilterFromPreferences(sharedPreferences);
			Log.i("TabActivity", filter.toString());
			elements = Util.filterResponse(elements, filter);
		}
		updateClosestTrashcan(elements);
	}

	public void updateClosestTrashcan(Collection<? extends LatLon> elements) {
		//		Set<LatLon> joined = new HashSet<>();
		//		joined.addAll(elements);
		//		joined.addAll(nearbyTrashCans);
		//		elements = joined;

		if (elements.isEmpty()) {
			closestTrashCan = null;
			ViewModelProviders.of(this).get(PageViewModel.class).mClosestCan.setValue(null);
		} else {
			List<? extends LatLon> sortedElements = elementsSortedByDistanceFrom(elements, lastKnownLocation);
			// no need to convert to points again
			nearbyTrashCans.clear();
			nearbyTrashCans.addAll(sortedElements);

			//			int i = 0;
			//			for (OverpassResponse.Element element : elements) {
			//				Log.i("TrashApp", (i++) + " " + element.toLocation() + " => " + lastKnownLocation.distanceTo(element.toLocation()));
			//			}

			LatLon closest = sortedElements.get(0);
			ViewModelProviders.of(this).get(PageViewModel.class).mClosestCan.setValue(closest);
			closestTrashCan = closest;

			// reset
			searchItaration = 0;
		}
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);

		if (requestCode == REQUEST_LOCATION_PERMS_CODE) {
			// just try to init the updates again
			if (requestLocationUpdates(false)) {
				lookForTrashCans();
			}
		}
	}

	void exitApp() {
		try {
			Intent homeIntent = new Intent(Intent.ACTION_MAIN);
			homeIntent.addCategory(Intent.CATEGORY_HOME);
			homeIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
			startActivity(homeIntent);
		} catch (Throwable throwable) {
			// Some devices/windowing modes (e.g. freeform) reject launching the HOME
			// activity from here. Just finish instead of crashing.
			Log.w("TrashApp", "Failed to launch home intent, finishing instead", throwable);
			finish();
		}
	}

}