package com.uitdrinkapp.app;

import android.os.Bundle;
import androidx.test.runner.AndroidJUnitRunner;
import com.uitdrinkapp.app.data.repository.RepositoryProvider;

/** Tests use the data kept on the device, even when local.properties points the app at Supabase. */
public final class LocalDataRunner extends AndroidJUnitRunner {
    @Override public void onCreate(Bundle arguments) {
        RepositoryProvider.useLocalData(); // Before the application, and any repository, is created.
        super.onCreate(arguments);
    }
}
