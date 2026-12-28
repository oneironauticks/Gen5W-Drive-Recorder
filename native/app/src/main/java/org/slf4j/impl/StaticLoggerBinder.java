package org.slf4j.impl;

import android.util.Log;

import org.slf4j.ILoggerFactory;
import org.slf4j.Logger;
import org.slf4j.helpers.MarkerIgnoringBase;
import org.slf4j.helpers.MessageFormatter;
import org.slf4j.spi.LoggerFactoryBinder;

/** Sends VTM's warnings and errors (a shader refused by the graphics chip, for example) to the log of the app. slf4j looks for a class with this name, and without it they all disappear silently. "no tile source is set", logged before the map file is known, is normal and dropped (eight lines at every start). */
public final class StaticLoggerBinder implements LoggerFactoryBinder {
    public static String REQUESTED_API_VERSION = "1.6.99";
    private static final StaticLoggerBinder ONE = new StaticLoggerBinder();
    public static StaticLoggerBinder getSingleton() { return ONE; }
    @Override public ILoggerFactory getLoggerFactory() { return new ILoggerFactory() { @Override public Logger getLogger(String name) { return new Out(name.substring(name.lastIndexOf('.') + 1)); } }; }
    @Override public String getLoggerFactoryClassStr() { return "Engine"; }

    private static final class Out extends MarkerIgnoringBase {
        Out(String name) { this.name = name; }
        private void put(String s, Object[] a) { if (s.equals("no tile source is set")) return; Log.w("Engine", name + ": " + MessageFormatter.arrayFormat(s, a).getMessage()); }
        @Override public boolean isTraceEnabled() { return false; }
        @Override public boolean isDebugEnabled() { return false; }
        @Override public boolean isInfoEnabled() { return false; }
        @Override public boolean isWarnEnabled() { return true; }
        @Override public boolean isErrorEnabled() { return true; }
        @Override public void trace(String s) { }
        @Override public void trace(String s, Object a) { }
        @Override public void trace(String s, Object a, Object b) { }
        @Override public void trace(String s, Object... a) { }
        @Override public void trace(String s, Throwable t) { }
        @Override public void debug(String s) { }
        @Override public void debug(String s, Object a) { }
        @Override public void debug(String s, Object a, Object b) { }
        @Override public void debug(String s, Object... a) { }
        @Override public void debug(String s, Throwable t) { }
        @Override public void info(String s) { }
        @Override public void info(String s, Object a) { }
        @Override public void info(String s, Object a, Object b) { }
        @Override public void info(String s, Object... a) { }
        @Override public void info(String s, Throwable t) { }
        @Override public void warn(String s) { put(s, null); }
        @Override public void warn(String s, Object a) { put(s, new Object[] { a }); }
        @Override public void warn(String s, Object a, Object b) { put(s, new Object[] { a, b }); }
        @Override public void warn(String s, Object... a) { put(s, a); }
        @Override public void warn(String s, Throwable t) { Log.w("Engine", name + ": " + s, t); }
        @Override public void error(String s) { put(s, null); }
        @Override public void error(String s, Object a) { put(s, new Object[] { a }); }
        @Override public void error(String s, Object a, Object b) { put(s, new Object[] { a, b }); }
        @Override public void error(String s, Object... a) { put(s, a); }
        @Override public void error(String s, Throwable t) { warn(s, t); }
    }
}
