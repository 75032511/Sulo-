package com.nebula.suli;

import android.app.Activity;
import android.app.AppComponentFactory;
import android.app.Application;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.Intent;
import android.os.Build;

public final class ModuleFactory extends AppComponentFactory {
    private AppComponentFactory hostFactory;

    private synchronized AppComponentFactory hostFactory(ClassLoader loader) {
        if (hostFactory == null) {
            try {
                hostFactory = (AppComponentFactory) loader.loadClass(
                    "androidx.core.app.CoreComponentFactory").getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("The original component factory is unavailable.", exception);
            }
        }
        return hostFactory;
    }

    @Override public Activity instantiateActivity(ClassLoader loader, String name, Intent intent)
            throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        if (name.equals(EntryActivity.SHOWER)) {
            try {
                return super.instantiateActivity(ModuleProvider.showerLoader(), name, intent);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                android.util.Log.w("SuliModules", "Could not instantiate shower home", failure);
                return EntryActivity.afterModuleFailure();
            }
        }
        if (name.equals("com.hualala.linyu.QrScanActivity")) {
            return super.instantiateActivity(ModuleProvider.showerLoader(), name, intent);
        }
        if (!EntryActivity.isDryerOnly() && Build.VERSION.SDK_INT >= 28 && name.equals(EntryActivity.DRYER_HOME)
                && (intent == null || !intent.getBooleanExtra(DryerOrders.EXTRA_SHOW_ORDERS, false))) {
            return new DryerHomeReturnActivity();
        }
        return hostFactory(loader).instantiateActivity(loader, name, intent);
    }

    @Override public Service instantiateService(ClassLoader loader, String name, Intent intent)
            throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        if (name.equals("com.hualala.linyu.service.ShowerWatchService")
                || name.equals("com.hualala.linyu.service.SettlementRetryService")
                || name.equals("androidx.camera.core.impl.MetadataHolderService")) {
            return super.instantiateService(ModuleProvider.showerLoader(), name, intent);
        }
        return hostFactory(loader).instantiateService(loader, name, intent);
    }

    @Override public Application instantiateApplication(ClassLoader loader, String name)
            throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        return hostFactory(loader).instantiateApplication(loader, name);
    }

    @Override public ContentProvider instantiateProvider(ClassLoader loader, String name)
            throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        return hostFactory(loader).instantiateProvider(loader, name);
    }

    @Override public BroadcastReceiver instantiateReceiver(ClassLoader loader, String name, Intent intent)
            throws ClassNotFoundException, InstantiationException, IllegalAccessException {
        if (name.equals("com.hualala.linyu.service.IslandStopReceiver")) {
            return super.instantiateReceiver(ModuleProvider.showerLoader(), name, intent);
        }
        return hostFactory(loader).instantiateReceiver(loader, name, intent);
    }
}
