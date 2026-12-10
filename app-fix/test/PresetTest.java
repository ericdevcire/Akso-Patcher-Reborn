import axoloti.job.JobContext;
import axoloti.objectlibrary.AxoObjects;
import axoloti.patch.PatchModel;
import axoloti.patch.PresetManager;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.preset.Preset;
import axoloti.swingui.MainFrame;
import axoloti.target.TargetModel;
import java.io.File;
import java.nio.file.*;

public class PresetTest {
    static int fails = 0;
    static void check(boolean c, String what) { System.out.println((c ? "OK   " : "FAIL ") + what); if (!c) fails++; }
    static String dump(PresetManager m) {
        StringBuilder s = new StringBuilder("[");
        for (int i = 1; i <= m.size(); i++) s.append(i).append(':').append(m.getName(i)).append(m.isFavourite(i) ? "*" : "").append(i < m.size() ? ", " : "");
        return s.append("]").toString();
    }
    static ParameterInstance param(PresetManager m, String obj, String name) {
        for (ParameterInstance p : m.getParameters()) if (p.getObjectInstance().getInstanceName().equals(obj) && p.getName().equals(name)) return p;
        throw new RuntimeException("no param " + obj + ":" + name);
    }
    static Object pv(ParameterInstance p, int i) { Preset pr = p.getPreset(i); return pr == null ? null : pr.getValue(); }

    public static void main(String[] a) throws Exception {
        new MainFrame(new String[0], TargetModel.getTargetModel());
        new AxoObjects();
        AxoObjects.loadAxoObjects(new JobContext());
        File f = new File(a[0]);
        PatchModel pm = PatchModel.open(f);
        PresetManager m = new PresetManager(pm);
        System.out.println("params: " + m.getParameters().size());
        for (ParameterInstance p : m.getParameters()) System.out.println("  " + p.getObjectInstance().getInstanceName() + ":" + p.getName() + " = " + p.getValue() + " presets " + p.getPresets());
        check(pm.getPresetBank() == null, "ancien patch : pas de presetbank");
        System.out.println("bank (derivee) " + dump(m));
        check(m.size() == 3, "3 presets derives");
        ParameterInstance saw = param(m, "saw_1", "pitch");
        ParameterInstance vcf = param(m, "vcf3_1", "pitch");
        Object saw2 = pv(saw, 2), vcf2 = pv(vcf, 2), saw3 = pv(saw, 3);
        System.out.println("saw p2=" + saw2 + " p3=" + saw3 + " vcf p2=" + vcf2);

        // add from current state
        saw.getController().changeValue(5.0);
        int n = m.add("Nouveau");
        check(n == 4 && m.size() == 4, "ajout -> preset 4");
        boolean all = true;
        for (ParameterInstance p : m.getParameters()) all &= p.getPreset(4) != null && p.getPreset(4).getValue().equals(p.getValue());
        check(all, "preset 4 contient tous les reglages (etat actuel)");
        check(pm.getNPresets() == 4, "NPresets = 4 (" + pm.getNPresets() + ")");
        check(pm.getNPresetEntries() >= m.getParameters().size(), "NPresetEntries >= nb reglages (" + pm.getNPresetEntries() + ")");

        m.rename(4, "Lead");
        m.setFavourite(2, true);
        System.out.println("apres renommer/favori " + dump(m));
        check(m.getName(4).equals("Lead") && m.isFavourite(2), "renommer + favori");

        int d = m.duplicate(2);
        System.out.println("apres dupliquer 2 " + dump(m));
        check(d == 3 && m.size() == 5, "dupliquer -> nouveau n 3");
        check(saw2.equals(pv(saw, 3)) && vcf2.equals(pv(vcf, 3)), "copie : memes valeurs que le 2");
        check(saw3.equals(pv(saw, 4)), "ancien 3 decale en 4");
        check(Double.valueOf(5.0).equals(pv(saw, 5)) && m.getName(5).equals("Lead"), "Lead decale en 5");

        m.swap(1, 2);
        System.out.println("apres echanger 1/2 " + dump(m));
        check(saw2.equals(pv(saw, 1)) && m.isFavourite(1), "echange : valeurs et nom suivent");

        m.delete(3);
        System.out.println("apres supprimer 3 " + dump(m));
        check(m.size() == 4 && saw3.equals(pv(saw, 3)) && m.getName(4).equals("Lead"), "supprimer : les suivants avancent");
        check(pv(saw, 5) == null, "plus de preset 5 dans les reglages");
        check(pm.getNPresets() == 4, "NPresets suit (4)");

        m.recall(1);
        check(saw.getValue().equals(saw2) && vcf.getValue().equals(vcf2), "rappel du preset 1 applique les valeurs");
        m.recall(4);
        check(saw.getValue().equals(5.0), "rappel Lead");

        String before = dump(m);
        pm.getDocumentRoot().getUndoManager().undo(); // recall 4
        pm.getDocumentRoot().getUndoManager().undo(); // recall 1
        pm.getDocumentRoot().getUndoManager().undo(); // delete
        System.out.println("apres 3 undo " + dump(m));
        check(m.size() == 5 && saw2.equals(pv(saw, 3)) && saw3.equals(pv(saw, 4)), "undo de la suppression");
        pm.getDocumentRoot().getUndoManager().redo();
        check(dump(m).equals(before), "redo");

        File out = new File(a[1]);
        check(pm.save(out), "sauvegarde");
        PatchModel pm2 = PatchModel.open(out);
        PresetManager m2 = new PresetManager(pm2);
        System.out.println("relu " + dump(m2));
        check(dump(m2).equals(before), "relecture : noms et favoris");
        check(saw3.equals(pv(param(m2, "saw_1", "pitch"), 3)), "relecture : valeurs");

        pm2.getController().writeCode();
        String cpp = new String(Files.readAllBytes(Paths.get(System.getProperty("user.home"), "Library/Akso/build/xpatch.cpp")));
        check(cpp.contains("NPRESETS = 4;"), "code : NPRESETS = 4");
        int i0 = cpp.indexOf("int32_t presets[NPRESETS]");
        System.out.println(cpp.substring(i0, Math.min(cpp.length(), i0 + 600)));
        boolean full = true;
        for (ParameterInstance p : m2.getParameters()) for (int i = 1; i <= m2.size(); i++) full &= p.getPreset(i) != null;
        check(full, "anciens presets completes : chaque preset contient tous les reglages");
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        System.exit(fails);
    }
}
