package com.tucambio.app;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelper;

/**
 * Helper de test en Java: FrameworkSQLiteOpenHelper es `internal` para
 * Kotlin, pero las migraciones Room necesitan un SupportSQLiteDatabase
 * sobre una base con esquema antiguo para verificarlas.
 */
public final class MigrationDb {

    private MigrationDb() { }

    public static final class Handle {
        private final FrameworkSQLiteOpenHelper helper;

        private Handle(FrameworkSQLiteOpenHelper helper) {
            this.helper = helper;
        }

        public SupportSQLiteDatabase getWritableDatabase() {
            return helper.getWritableDatabase();
        }

        public void close() {
            helper.close();
        }
    }

    @NonNull
    public static Handle open(@NonNull Context context, @NonNull String name) {
        SupportSQLiteOpenHelper.Callback callback = new SupportSQLiteOpenHelper.Callback(1) {
            @Override
            public void onCreate(@NonNull SupportSQLiteDatabase db) { }

            @Override
            public void onUpgrade(@NonNull SupportSQLiteDatabase db, int oldVersion, int newVersion) { }
        };
        return new Handle(new FrameworkSQLiteOpenHelper(context, name, callback, false));
    }
}
