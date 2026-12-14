package axoloti.connection;

import axoloti.live.host.HostLiveSession;
import axoloti.target.TargetModel;
import java.io.IOException;

/**
 * Host-aware CConnection: delegates 100% to USBBulkConnection_v2 when an Akso Core
 * is connected, and seamlessly routes Live stop, preset recall, and UI keyboard MIDI
 * to HostLiveSession when no Core is connected.
 */
public class CConnection {

    private static USBBulkConnection_v2 conn = null;

    private CConnection() {
    }

    public static IConnection getConnection() {
        if (conn == null) {
            conn = new USBBulkConnection_v2(TargetModel.getTargetModel()) {
                @Override
                public void transmitStop() throws IOException {
                    if (isConnected()) {
                        super.transmitStop();
                    } else {
                        HostLiveSession.stopActive();
                    }
                }

                @Override
                public void transmitRecallPreset(int presetNo) throws IOException {
                    if (isConnected()) {
                        super.transmitRecallPreset(presetNo);
                    } else {
                        HostLiveSession s = HostLiveSession.getActive();
                        if (s != null) {
                            s.recallPreset(presetNo);
                        }
                    }
                }

                @Override
                public void sendMidi(int cable, byte status, byte data1, byte data2) throws IOException {
                    if (isConnected()) {
                        super.sendMidi(cable, status, data1, data2);
                    } else {
                        HostLiveSession.injectMidiIfActive(status & 0xFF, data1 & 0x7F, data2 & 0x7F);
                    }
                }

                @Override
                public void showConnect() {
                    // Auto-switch: stop any standalone Host Live session when hardware Core connects
                    if (HostLiveSession.isActive()) {
                        HostLiveSession.stopActive();
                    }
                    super.showConnect();
                }
            };
        }
        return conn;
    }
}
