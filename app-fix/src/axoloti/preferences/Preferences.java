/**
 * Copyright (C) 2013, 2014 Johannes Taelman
 *
 * This file is part of Axoloti.
 *
 * Axoloti is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * Axoloti is distributed in the hope that it will be useful, but WITHOUT ANY
 * WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
 * A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * Axoloti. If not, see <http://www.gnu.org/licenses/>.
 */
package axoloti.preferences;

import axoloti.Axoloti;
import axoloti.Version;
import axoloti.live.host.HostDeviceManager;
import axoloti.objectlibrary.AxoFileLibrary;
import axoloti.objectlibrary.AxoGitLibrary;
import axoloti.objectlibrary.AxolotiLibrary;
import axoloti.patch.PatchViewType;
import axoloti.utils.ListUtils;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.simpleframework.xml.Attribute;
import org.simpleframework.xml.Element;
import org.simpleframework.xml.ElementList;
import org.simpleframework.xml.ElementListUnion;
import org.simpleframework.xml.ElementMap;
import org.simpleframework.xml.Root;
import org.simpleframework.xml.Serializer;
import org.simpleframework.xml.core.Persist;
import org.simpleframework.xml.core.Persister;

/**
 * Akso Preferences with added Host Audio In/Out and MIDI In/Out device settings
 * for standalone Live mode without a connected Akso Core.
 */
@Root(name = "preferences")
public class Preferences {

    @Attribute(required = false)
    private String appVersion;

    @Element(required = false)
    private String CurrentFileDirectory;

    @Deprecated
    @Element(required = false)
    private String ObjectSearchPath;

    @Element(required = false)
    private String ComPortName;

    @Element(required = false)
    private Integer PollInterval;

    @Element(required = false)
    private Boolean MouseDialAngular;

    @Element(required = false)
    private Boolean MouseDoNotRecenterWhenAdjustingControls;

    @Element(required = false)
    private Boolean ExpertMode;

    @ElementList(required = false)
    private ArrayList<String> recentFiles = new ArrayList<>();

    @ElementList(required = false)
    private ArrayList<String> favoriteObjects = new ArrayList<>();

    @Element(required = false)
    private String MidiInputDevice;

    @Element(required = false)
    private String MidiOutputDevice;

    @Element(required = false)
    private String AudioInputDevice;

    @Element(required = false)
    private String AudioOutputDevice;

    @Element(required = false)
    private Integer AudioInputChannel;

    @Element(required = false)
    private Integer AudioOutputChannel;

    @Element(required = false)
    private Integer AudioBufferSize;

    @Element(required = false)
    private String RuntimeDir;

    @Element(required = false)
    private String FirmwareDir;

    @Element(required = false)
    private String FavouriteDir;

    @Element(required = false)
    private String ControllerObject;

    @Element(required = false)
    private Boolean ControllerEnabled;

    @Element(required = false)
    private String themePath;

    @Element(required = false)
    private PatchViewType patchViewType;

    @Element(required = false)
    private Boolean mouseWheelPanEnabled;

    @Element(required = false)
    private String AiProviderId;

    @Element(required = false)
    private String AiModel;

    @Element(required = false)
    private String AiEndpoint;

    @Element(required = false)
    private String AiApiKey;

    @Element(required = false)
    private Boolean AiApiServerEnabled;

    @Element(required = false)
    private Integer AiApiServerPort;

    @ElementMap(required = false, entry = "Boards", key = "cpuid", attribute = true, inline = true)
    private HashMap<String, String> BoardNames;

    @ElementListUnion({
        @ElementList(entry = "gitlib", type = AxoGitLibrary.class, inline = true, required = false),
        @ElementList(entry = "filelib", type = AxoFileLibrary.class, inline = true, required = false)
    })
    private ArrayList<AxolotiLibrary> libraries;

    private String[] ObjectPath;
    private boolean isDirty = false;
    private final int nRecentFiles = 16;
    private final int minimumPollInterval = 20;

    private static Preferences singleton;
    private static final CopyOnWriteArrayList<Runnable> hostAudioMidiListeners = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> recentFilesListeners = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> favoriteObjectsListeners = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Runnable> aiConfigListeners = new CopyOnWriteArrayList<>();

    protected Preferences() {
        if (CurrentFileDirectory == null) {
            CurrentFileDirectory = "";
        }
        ObjectSearchPath = null;
        if (PollInterval == null) {
            PollInterval = 50;
        }
        if (MouseDialAngular == null) {
            MouseDialAngular = false;
        }
        if (MouseDoNotRecenterWhenAdjustingControls == null) {
            MouseDoNotRecenterWhenAdjustingControls = false;
        }
        if (ExpertMode == null) {
            ExpertMode = false;
        }
        if (FavouriteDir == null) {
            FavouriteDir = "";
        }
        if (BoardNames == null) {
            BoardNames = new HashMap<>();
        }
        if (ControllerObject == null) {
            ControllerObject = "";
            ControllerEnabled = false;
        }
        if (libraries == null) {
            libraries = new ArrayList<>();
        }
    }

    public static void addHostAudioMidiListener(Runnable r) {
        if (r != null) {
            hostAudioMidiListeners.addIfAbsent(r);
        }
    }

    public static void removeHostAudioMidiListener(Runnable r) {
        hostAudioMidiListeners.remove(r);
    }

    public void notifyHostAudioMidiChanged() {
        for (Runnable r : hostAudioMidiListeners) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void addRecentFilesListener(Runnable r) {
        if (r != null) {
            recentFilesListeners.addIfAbsent(r);
        }
    }

    public static void removeRecentFilesListener(Runnable r) {
        recentFilesListeners.remove(r);
    }

    public void notifyRecentFilesChanged() {
        for (Runnable r : recentFilesListeners) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    // --- Favorite objects in node selector ---

    public static void addFavoriteObjectsListener(Runnable r) {
        if (r != null) {
            favoriteObjectsListeners.addIfAbsent(r);
        }
    }

    public static void removeFavoriteObjectsListener(Runnable r) {
        favoriteObjectsListeners.remove(r);
    }

    public void notifyFavoriteObjectsChanged() {
        for (Runnable r : favoriteObjectsListeners) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public List<String> getFavoriteObjects() {
        if (favoriteObjects == null) {
            favoriteObjects = new ArrayList<>();
        }
        return new ArrayList<>(favoriteObjects);
    }

    public boolean isFavoriteObject(String objectId) {
        if (objectId == null || favoriteObjects == null) {
            return false;
        }
        return favoriteObjects.contains(objectId);
    }

    public boolean toggleFavoriteObject(String objectId) {
        if (objectId == null || objectId.isEmpty()) {
            return false;
        }
        if (favoriteObjects == null) {
            favoriteObjects = new ArrayList<>();
        }
        boolean nowFavorite;
        if (favoriteObjects.contains(objectId)) {
            favoriteObjects.remove(objectId);
            nowFavorite = false;
        } else {
            favoriteObjects.add(objectId);
            nowFavorite = true;
        }
        setDirty();
        savePrefs();
        notifyFavoriteObjectsChanged();
        return nowFavorite;
    }

    // --- Host Audio & MIDI preferences ---

    public String getAudioInputDevice() {
        if (AudioInputDevice == null || AudioInputDevice.isEmpty()) {
            return HostDeviceManager.SYSTEM_DEFAULT;
        }
        return AudioInputDevice;
    }

    public void setAudioInputDevice(String dev) {
        String val = (dev == null || dev.isEmpty()) ? HostDeviceManager.SYSTEM_DEFAULT : dev;
        if (Objects.equals(AudioInputDevice, val)) {
            return;
        }
        AudioInputDevice = val;
        setDirty();
    }

    public String getAudioOutputDevice() {
        if (AudioOutputDevice == null || AudioOutputDevice.isEmpty()) {
            return HostDeviceManager.SYSTEM_DEFAULT;
        }
        return AudioOutputDevice;
    }

    public void setAudioOutputDevice(String dev) {
        String val = (dev == null || dev.isEmpty()) ? HostDeviceManager.SYSTEM_DEFAULT : dev;
        if (Objects.equals(AudioOutputDevice, val)) {
            return;
        }
        AudioOutputDevice = val;
        setDirty();
    }

    public int getAudioInputChannel() {
        if (AudioInputChannel == null || AudioInputChannel < 1 || AudioInputChannel > 256) {
            return 1;
        }
        return AudioInputChannel;
    }

    public void setAudioInputChannel(int startChannel) {
        int clamped = Math.max(1, Math.min(256, startChannel));
        if (AudioInputChannel != null && AudioInputChannel == clamped) {
            return;
        }
        AudioInputChannel = clamped;
        setDirty();
    }

    public int getAudioOutputChannel() {
        if (AudioOutputChannel == null || AudioOutputChannel < 1 || AudioOutputChannel > 256) {
            return 1;
        }
        return AudioOutputChannel;
    }

    public void setAudioOutputChannel(int startChannel) {
        int clamped = Math.max(1, Math.min(256, startChannel));
        if (AudioOutputChannel != null && AudioOutputChannel == clamped) {
            return;
        }
        AudioOutputChannel = clamped;
        setDirty();
    }

    public int getAudioBufferSize() {
        if (AudioBufferSize == null || AudioBufferSize < 32 || AudioBufferSize > 4096) {
            return 512;
        }
        return AudioBufferSize;
    }

    public void setAudioBufferSize(int size) {
        int clamped = Math.max(32, Math.min(4096, size));
        if (AudioBufferSize != null && AudioBufferSize == clamped) {
            return;
        }
        AudioBufferSize = clamped;
        setDirty();
    }

    public String getMidiInputDevice() {
        if (MidiInputDevice == null || MidiInputDevice.isEmpty()) {
            return HostDeviceManager.ALL_MIDI_INPUTS;
        }
        return MidiInputDevice;
    }

    public void setMidiInputDevice(String dev) {
        String val = (dev == null || dev.isEmpty()) ? HostDeviceManager.ALL_MIDI_INPUTS : dev;
        if (Objects.equals(MidiInputDevice, val)) {
            return;
        }
        MidiInputDevice = val;
        setDirty();
    }

    public String getMidiOutputDevice() {
        if (MidiOutputDevice == null || MidiOutputDevice.isEmpty()) {
            return HostDeviceManager.NONE;
        }
        return MidiOutputDevice;
    }

    public void setMidiOutputDevice(String dev) {
        String val = (dev == null || dev.isEmpty()) ? HostDeviceManager.NONE : dev;
        if (Objects.equals(MidiOutputDevice, val)) {
            return;
        }
        MidiOutputDevice = val;
        setDirty();
    }

    // --- Standard Axoloti/Akso Preferences API ---

    public String getFavouriteDir() {
        return FavouriteDir;
    }

    public void setFavouriteDir(String favouriteDir) {
        if (FavouriteDir != null && FavouriteDir.equals(favouriteDir)) {
            return;
        }
        this.FavouriteDir = favouriteDir;
        setDirty();
    }

    @Persist
    public void persist() {
        appVersion = Version.AXOLOTI_SHORT_VERSION;
    }

    void setDirty() {
        isDirty = true;
    }

    void clearDirty() {
        isDirty = false;
    }

    public List<AxolotiLibrary> getLibraries() {
        return ListUtils.export(libraries);
    }

    public AxolotiLibrary getLibrary(String id) {
        if (libraries == null) {
            return null;
        }
        for (AxolotiLibrary lib : libraries) {
            if (lib.getId().equals(id)) {
                return lib;
            }
        }
        return null;
    }

    public List<String> getObjectSearchPath() {
        if (ObjectPath == null) {
            buildObjectSearchPatch();
        }
        ArrayList<String> list = new ArrayList<>();
        if (ObjectPath != null) {
            for (String s : ObjectPath) {
                list.add(s);
            }
        }
        return list;
    }

    public void updateLibrary(String id, AxolotiLibrary newlib) {
        boolean found = false;
        for (AxolotiLibrary lib : libraries) {
            if (lib.getId().equals(id)) {
                if (lib != newlib) {
                    int idx = libraries.indexOf(lib);
                    libraries.set(idx, newlib);
                }
                found = true;
                break;
            }
        }
        if (!found) {
            libraries.add(newlib);
        }
        buildObjectSearchPatch();
        setDirty();
    }

    public void removeLibrary(String id) {
        for (AxolotiLibrary lib : libraries) {
            if (lib.getId().equals(id)) {
                libraries.remove(lib);
                buildObjectSearchPatch();
                setDirty();
                return;
            }
        }
    }

    public void enableLibrary(String id, boolean e) {
        for (AxolotiLibrary lib : libraries) {
            if (lib.getId().equals(id)) {
                lib.setEnabled(e);
                buildObjectSearchPatch();
                setDirty();
                return;
            }
        }
    }

    public String getCurrentFileDirectory() {
        return CurrentFileDirectory;
    }

    public int getPollInterval() {
        if (PollInterval == null || PollInterval < minimumPollInterval) {
            return minimumPollInterval;
        }
        return PollInterval;
    }

    public void setPollInterval(int i) {
        if (i < minimumPollInterval) {
            i = minimumPollInterval;
        }
        PollInterval = i;
        setDirty();
    }

    public void setCurrentFileDirectory(String CurrentFileDirectory) {
        if (this.CurrentFileDirectory != null && this.CurrentFileDirectory.equals(CurrentFileDirectory)) {
            return;
        }
        this.CurrentFileDirectory = CurrentFileDirectory;
        savePrefs();
        setDirty();
    }

    static String getPrefsFileLoc() {
        return "axoloti.prefs";
    }

    public static void loadDefaultPreferences() {
        singleton = new Preferences();
    }

    public static Preferences getPreferences() {
        if (singleton == null) {
            File p = new File(getPrefsFileLoc());
            if (p.exists()) {
                Preferences t = null;
                Serializer serializer = new Persister();
                try {
                    t = serializer.read(Preferences.class, p);
                } catch (Exception ex) {
                    Logger.getLogger(Preferences.class.getName()).log(Level.SEVERE, null, ex);
                    Logger.getLogger(Preferences.class.getName()).log(Level.INFO, "Attempt to load preferenced in relaxed mode");
                    try {
                        t = serializer.read(Preferences.class, p, false);
                    } catch (Exception ex1) {
                        Logger.getLogger(Preferences.class.getName()).log(Level.SEVERE, null, ex1);
                    }
                }
                if (t == null) {
                    t = new Preferences();
                }
                singleton = t;
                if (t.libraries.isEmpty()) {
                    t.resetLibraries(false);
                }
                t.buildObjectSearchPatch();
                t.clearDirty();
            } else {
                singleton = new Preferences();
                singleton.resetLibraries(false);
            }
        }
        return singleton;
    }

    public void savePrefs() {
        Logger.getLogger(Preferences.class.getName()).log(Level.INFO, "Saving preferences...");
        Serializer serializer = new Persister();
        File f = new File(getPrefsFileLoc());
        Logger.getLogger(Preferences.class.getName()).log(Level.INFO, "Preferences path: {0}", f.getAbsolutePath());
        try {
            serializer.write(this, f);
        } catch (Exception ex) {
            Logger.getLogger(Preferences.class.getName()).log(Level.SEVERE, null, ex);
        }
        clearDirty();
    }

    public String getComPortName() {
        return ComPortName;
    }

    public void setComPortName(String ComPortName) {
        if (this.ComPortName != null && this.ComPortName.equals(ComPortName)) {
            return;
        }
        this.ComPortName = ComPortName;
        setDirty();
    }

    public Boolean getMouseDialAngular() {
        return MouseDialAngular != null ? MouseDialAngular : Boolean.FALSE;
    }

    public void setMouseDialAngular(boolean MouseDialAngular) {
        if (this.MouseDialAngular != null && this.MouseDialAngular == MouseDialAngular) {
            return;
        }
        this.MouseDialAngular = MouseDialAngular;
        setDirty();
    }

    public boolean getMouseDoNotRecenterWhenAdjustingControls() {
        return MouseDoNotRecenterWhenAdjustingControls != null && MouseDoNotRecenterWhenAdjustingControls;
    }

    public void setMouseDoNotRecenterWhenAdjustingControls(boolean b) {
        if (this.MouseDoNotRecenterWhenAdjustingControls != null && this.MouseDoNotRecenterWhenAdjustingControls == b) {
            return;
        }
        this.MouseDoNotRecenterWhenAdjustingControls = b;
        setDirty();
    }

    public Boolean getExpertMode() {
        return ExpertMode != null ? ExpertMode : Boolean.FALSE;
    }

    public List<String> getRecentFiles() {
        if (recentFiles == null) {
            recentFiles = new ArrayList<>();
        }
        return ListUtils.export(recentFiles);
    }

    public void addRecentFile(String filename) {
        if (filename == null || filename.trim().isEmpty()) {
            return;
        }
        if (recentFiles == null) {
            recentFiles = new ArrayList<>();
        }
        if (!recentFiles.isEmpty() && filename.equals(recentFiles.get(recentFiles.size() - 1))) {
            return;
        }
        recentFiles.remove(filename);
        while (recentFiles.size() >= nRecentFiles) {
            recentFiles.remove(0);
        }
        recentFiles.add(filename);
        setDirty();
        savePrefs();
        notifyRecentFilesChanged();
    }

    public String getBoardName(String cpu) {
        if (cpu == null) {
            return null;
        }
        if (BoardNames.containsKey(cpu)) {
            return BoardNames.get(cpu);
        }
        return null;
    }

    public void setBoardName(String cpuid, String name) {
        if (name == null) {
            BoardNames.remove(cpuid);
        } else {
            BoardNames.put(cpuid, name);
        }
        setDirty();
    }

    public String getControllerObject() {
        return ControllerObject;
    }

    public void setControllerObject(String s) {
        if (ControllerObject != null && ControllerObject.equals(s)) {
            return;
        }
        ControllerObject = s;
        setDirty();
    }

    public void setControllerEnabled(boolean b) {
        if (ControllerEnabled != null && ControllerEnabled == b) {
            return;
        }
        ControllerEnabled = b;
        setDirty();
    }

    public boolean isControllerEnabled() {
        return ControllerEnabled != null && ControllerEnabled;
    }

    public final void resetLibraries(boolean delete) {
        libraries = new ArrayList<>();
        try {
            AxoGitLibrary factory = new AxoGitLibrary(
                    "factory",
                    "git",
                    new File(Axoloti.defaultObjectLibraryDirectory() + File.separator + "akso-factory").getCanonicalPath() + File.separator,
                    true,
                    "https://github.com/zrna-research/akso-factory.git",
                    false
            );
            libraries.add(factory);
            libraries.add(new AxoFileLibrary(
                    "home",
                    "local",
                    new File(Axoloti.defaultObjectLibraryDirectory()).getCanonicalPath() + File.separator,
                    true
            ));
            libraries.add(new AxoGitLibrary(
                    "community",
                    "git",
                    new File(Axoloti.defaultObjectLibraryDirectory() + File.separator + "akso-community").getCanonicalPath() + File.separator,
                    true,
                    "https://github.com/zrna-research/akso-community.git",
                    false
            ));
        } catch (IOException ex) {
            Logger.getLogger(Preferences.class.getName()).log(Level.SEVERE, null, ex);
        }
        buildObjectSearchPatch();
    }

    private void buildObjectSearchPatch() {
        ArrayList<String> objPath = new ArrayList<>();
        for (AxolotiLibrary lib : libraries) {
            if (lib.getEnabled()) {
                String p = lib.getLocalLocation() + "objects";
                if (!objPath.contains(p)) {
                    objPath.add(p);
                }
            }
        }
        ObjectPath = objPath.toArray(new String[0]);
    }

    public String getThemePath() {
        return themePath;
    }

    public void setThemePath(String themePath) {
        if (this.themePath != null && this.themePath.equals(themePath)) {
            return;
        }
        this.themePath = themePath;
        setDirty();
    }

    public void setPatchViewType(PatchViewType patchViewType) {
        if (this.patchViewType == patchViewType) {
            return;
        }
        this.patchViewType = patchViewType;
        setDirty();
    }

    public PatchViewType getPatchViewType() {
        if (patchViewType == null) {
            return PatchViewType.SWING;
        }
        return patchViewType;
    }

    public void setMouseWheelPan(Boolean mouseWheelPan) {
        if (this.mouseWheelPanEnabled != null && this.mouseWheelPanEnabled.equals(mouseWheelPan)) {
            return;
        }
        this.mouseWheelPanEnabled = mouseWheelPan;
        setDirty();
    }

    public Boolean getMouseWheelPan() {
        if (mouseWheelPanEnabled == null) {
            return Boolean.FALSE;
        }
        return mouseWheelPanEnabled;
    }

    // --- AI Agent & Patcher API preferences ---

    public static void addAiConfigListener(Runnable r) {
        if (r != null) {
            aiConfigListeners.addIfAbsent(r);
        }
    }

    public static void removeAiConfigListener(Runnable r) {
        aiConfigListeners.remove(r);
    }

    public void notifyAiConfigChanged() {
        for (Runnable r : aiConfigListeners) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public String getAiProviderId() {
        return AiProviderId != null ? AiProviderId : "";
    }

    public void setAiProviderId(String id) {
        String v = id != null ? id.trim() : "";
        if (Objects.equals(AiProviderId, v)) {
            return;
        }
        AiProviderId = v;
        setDirty();
    }

    public String getAiModel() {
        return AiModel != null ? AiModel : "";
    }

    public void setAiModel(String model) {
        String v = model != null ? model.trim() : "";
        if (Objects.equals(AiModel, v)) {
            return;
        }
        AiModel = v;
        setDirty();
    }

    public String getAiEndpoint() {
        return AiEndpoint != null ? AiEndpoint : "";
    }

    public void setAiEndpoint(String endpoint) {
        String v = endpoint != null ? endpoint.trim() : "";
        if (Objects.equals(AiEndpoint, v)) {
            return;
        }
        AiEndpoint = v;
        setDirty();
    }

    public String getAiApiKey() {
        return AiApiKey != null ? AiApiKey : "";
    }

    public void setAiApiKey(String key) {
        String v = key != null ? key.trim() : "";
        if (Objects.equals(AiApiKey, v)) {
            return;
        }
        AiApiKey = v;
        setDirty();
    }

    public boolean isAiApiServerEnabled() {
        return AiApiServerEnabled == null || AiApiServerEnabled.booleanValue();
    }

    public void setAiApiServerEnabled(boolean enabled) {
        if (AiApiServerEnabled != null && AiApiServerEnabled.booleanValue() == enabled) {
            return;
        }
        AiApiServerEnabled = Boolean.valueOf(enabled);
        setDirty();
    }

    public int getAiApiServerPort() {
        if (AiApiServerPort == null || AiApiServerPort.intValue() < 1024 || AiApiServerPort.intValue() > 65535) {
            return 8765;
        }
        return AiApiServerPort.intValue();
    }

    public void setAiApiServerPort(int port) {
        int clamped = (port >= 1024 && port <= 65535) ? port : 8765;
        if (AiApiServerPort != null && AiApiServerPort.intValue() == clamped) {
            return;
        }
        AiApiServerPort = Integer.valueOf(clamped);
        setDirty();
    }
}
