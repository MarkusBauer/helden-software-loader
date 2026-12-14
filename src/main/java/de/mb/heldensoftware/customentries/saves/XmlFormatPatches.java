package de.mb.heldensoftware.customentries.saves;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.mb.heldensoftware.customentries.InstrumentationEngine;
import de.mb.heldensoftware.customentries.ModsDatenParserBugPatcher;
import de.mb.heldensoftware.customentries.config.*;
import helden.Version;
import helden.framework.Einstellungen;
import helden.framework.held.persistenz.SigTool;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.swing.*;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.*;

public class XmlFormatPatches {

    private static final boolean IS_BEFORE_560 = Version.versionStringToNummer(Version.getVersion()) < Version.versionStringToNummer("5.6.0");
    private static final boolean EXTENSIONS_IN_RKP_SUPPORTED = Version.versionStringToNummer(Version.getVersion()) >= Version.versionStringToNummer("5.6.1");

    private static ExtensionRegistry registry;

    public static ExtensionRegistry getRegistry() {
        if (registry == null) {
            registry = new ExtensionRegistry();
        }
        return registry;
    }

    public static void patchXmlFormat() {
        try {
            InstrumentationEngine inst = new InstrumentationEngine("helden.framework.held.persistenz.BasisXMLPersistierer");
            inst.addMethodInstrumentation("getSFElement",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class.getMethod("afterGetSFElement", Element.class))
            );
            inst.addMethodInstrumentation("getVSFElement",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class.getMethod("afterGetVSFElement", Element.class))
            );
            inst.addMethodInstrumentation("getVorteil",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class.getMethod("afterGetVorteil", ArrayList.class))
            );
            inst.addMethodInstrumentation("getZauberElement",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class.getMethod("afterGetZauberElement", Element.class))
            );
            inst.patchClass();

            InstrumentationEngine inst2 = new InstrumentationEngine("helden.framework.held.persistenz.XMLPersistierer");
            inst2.addMethodInstrumentation("getHeldenXMLDocument",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class.getMethod("afterHeldenXMLDocument", Document.class))
            );
            inst2.patchClass();

            InstrumentationEngine inst3 = new InstrumentationEngine("helden.framework.held.persistenz.XMLParser");
            inst3.addMethodInstrumentation(new InstrumentationEngine.MethodSelector(
                    "ladeHelden",
                    (desc) -> desc.startsWith("(Lorg/w3c/dom/Document;"),
                    new InstrumentationEngine.MethodArgumentModifier(XmlFormatPatches.class.getMethod("beforeLadeHelden", Document.class), 1)
            ));
            inst3.patchClass();

            InstrumentationEngine inst4 = new InstrumentationEngine("helden.framework.held.persistenz.ModsDatenParser");
            if (IS_BEFORE_560) {
                // fix a but in pre-5.6.0
                inst4.addMethodInstrumentation("einlesenTalent",
                        new InstrumentationEngine.MethodResultAModifier(ModsDatenParserBugPatcher.class, "afterEinlesenTalent", "Ljava/lang/Object")
                );
            }
            inst4.addMethodInstrumentation("einlesenRKPVariante",
                    new InstrumentationEngine.MethodArgumentModifier(XmlFormatPatches.class.getMethod("beforeEinlesenRKPVariante", Node.class), 1)
            );
            inst4.addMethodInstrumentation("einlesenRKPVariante",
                    new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class, "afterEinlesenRKPVariante", "Ljava/lang/Object")
            );
            inst4.patchClass();

            if (EXTENSIONS_IN_RKP_SUPPORTED) {
                InstrumentationEngine inst5 = new InstrumentationEngine("helden.model.EigeneErweiterungenStorage");
                inst5.addMethodInstrumentation("getXMLWithMods",
                        new InstrumentationEngine.MethodResultAModifier(XmlFormatPatches.class, "afterGetXMLWithMods")
                );
                inst5.patchClass();
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }


    public static Element afterGetSFElement(Element result) {
        String sfEEId = getRegistry().getSonderfertigkeitEEID(result.getAttribute("name"));
        if (sfEEId != null) {
            result.setAttribute("eeid", sfEEId);
        }

        // <zauber name="...">, <auswahl name="...">, <wahl value="..."> => ... eeid="..."
        addRegistryEEIDs(result);
        return result;
    }

    public static Element afterGetVSFElement(Element result) {
        // <verbilligtesonderfertigkeit name="..."> => <verbilligtesonderfertigkeit name="..." eeid="...">
        String sfEEId = getRegistry().getSonderfertigkeitEEID(result.getAttribute("name"));
        if (sfEEId != null) {
            result.setAttribute("eeid", sfEEId);
        }
        // <auswahl auswahl="..."> => ... eeid="..."
        addRegistryEEIDs(result);
        return result;
    }

    public static ArrayList<Element> afterGetVorteil(ArrayList<Element> result) {
        // TODO Vorteil für Liturgie???
        // <vorteil name="..." value="..."> => <vorteil name="..." value="..." valueeeid="...">
        for (Element vorteil : result) {
            String eeid = getRegistry().getZauberEEID(vorteil.getAttribute("value"));
            if (eeid != null) {
                vorteil.setAttribute("valueeeid", eeid);
            }
        }
        return result;
    }


    public static Element afterGetZauberElement(Element result) {
        // <zauber name="..."> => <zauber name="..." eeid="..." ...>
        // <zauber name="..." repraesentation="..."> => <zauber ... eeid="..." repraesentationeeid="...">
        String eeid = getRegistry().getZauberEEID(result.getAttribute("name"));
        if (eeid != null) {
            result.setAttribute("eeid", eeid);
        }
        String reprEEID = getRegistry().getEEID(ExtensionRegistry.REPRAESENTATION, result.getAttribute("repraesentation"));
        if (reprEEID != null) {
            result.setAttribute("repraesentationeeid", reprEEID);
        }
        return result;
    }


    public static Node afterGetXMLWithMods(Node n) {
        Element rkp = (Element) n;
        if (rkp.getTagName().equals("eigenerasse") || rkp.getTagName().equals("eigenekultur") || rkp.getTagName().equals("eigeneprofession")) {
            NodeList nl = rkp.getElementsByTagName("mods");
            if (nl.getLength() > 0) {
                addModsToHeldOrRKP(rkp, (Element) nl.item(0));
            } else {
                Element mods = rkp.getOwnerDocument().createElement("mods");
                rkp.insertBefore(mods, rkp.getFirstChild());
                addModsToHeldOrRKP(rkp, mods);
            }
        }
        return n;
    }

    public static Document afterHeldenXMLDocument(Document result) {
        for (Element held : elements(result.getElementsByTagName("held"))) {
            Element mods = (Element) held.getElementsByTagName("mods").item(0);
            addModsToHeldOrRKP(held, mods);
        }
        dropSignatures(result);
        SigTool.getInstance().sign(result);
        return result;
    }

    private static void addModsToHeldOrRKP(Element held, Element mods) {
        HashSet<String> usedEEIDs = new HashSet<>();
        collectEEIDs(held, (element, attr, eeid) -> addModWithDependencies(mods, eeid, usedEEIDs));
        sortModsChildren(mods);
    }

    /**
     * Adds our mod for eeid, and the mods it references itself (e.g. a Repräsentation references its SFs).
     */
    private static void addModWithDependencies(Element mods, String eeid, HashSet<String> usedEEIDs) {
        Element mod = getRegistry().getXML(eeid);
        if (mod == null || !usedEEIDs.add(eeid)) {
            return;
        }
        mods.insertBefore(mods.getOwnerDocument().importNode(mod, true), mods.getFirstChild());
        collectEEIDs(mod, (element, attr, dependency) -> addModWithDependencies(mods, dependency, usedEEIDs));
    }

    private static void sortModsChildren(Element mods) {
        ArrayList<Element> children = elements(mods.getChildNodes());
        children.sort(Comparator.comparingInt(a -> modOrder(a.getTagName())));
        for (Element child : children) {
            mods.appendChild(child);
        }
    }

    private static int modOrder(String tagname) {
        switch (tagname) {
            case "eigenestalent":
                return 0;
            case "eigenesonderfertigkeit":
            case "eigeneliturgie":
                return 1;
            case "eigenerepraesentation":
                return 2;
            case "eigenerzauber":
            case "eigenermyranischerzauber":
                return 3;
            case "eigeneformel":
                return 4;
            case "eigenervorteil":
                return 5;
            default:
                return 6;
        }
    }

    private static void dropSignatures(Document doc) {
        for (Element e : elements(doc.getElementsByTagName("Signature"))) {
            if (e.getParentNode() == doc.getDocumentElement()) {
                e.getParentNode().removeChild(e);
            }
        }
    }


    public static Document beforeLadeHelden(Document doc) {
        SigTool.VerfiyStatus originalStatus = SigTool.getInstance().verify(doc);
        HeldenLadeFixer fixer = new HeldenLadeFixer(true);

        for (Element held : elements(doc.getElementsByTagName("held"))) {
            fixer.stripKnownMods(held, getChild(held, "mods"));
        }

        String msg = fixer.newJsonOverview();
        if (!msg.isEmpty()) {
            try {
                File importfile = new File(new File(Einstellungen.getInstance().getPfade().getPfad("heldenPfad")).getParent(), "erweiterungen-import.yaml");
                fixer.importJsonsToConfigFile(importfile);
                JOptionPane.showMessageDialog(null, "Neue Erweiterungen gespeichert in " + importfile + ":\n" + msg + "\n\nSie stehen möglicherweise erst nach einem Neustart vollständig zur Verfügung.");
            } catch (Exception e) {
                JOptionPane.showMessageDialog(null, "Fehler beim Speichern der Erweiterungen: " + e.getMessage(), "Fehler", JOptionPane.ERROR_MESSAGE);
            }
        }

        // nosig stays nosig, failed stays failed, but ok might turn to failed => any change here was "OK" => "FAILED"
        if (originalStatus != SigTool.getInstance().verify(doc)) {
            dropSignatures(doc);
            SigTool.getInstance().sign(doc);
        }
        return doc;
    }


    /**
     * Before the parser sees a RKP: drop mods and references that we provide ourselves (matched by name and type, the
     * ID format is irrelevant). Unknown mods and their references stay, the parser registers them as usual.
     */
    public static Node beforeEinlesenRKPVariante(Node n) {
        Element rkp = (Element) n.cloneNode(true);
        // not interactive: RKP files are read on every start
        new HeldenLadeFixer(false).stripKnownMods(rkp, getChild(rkp, "mods"));
        return rkp;
    }

    /**
     * After parsing: keep the XML the parser stored (no mods, corrected IDs), but add the EEIDs of our own objects again,
     * so that saving a Held or RKP can find them and add their mods.
     */
    public static Object afterEinlesenRKPVariante(Object o) {
        if (!EXTENSIONS_IN_RKP_SUPPORTED || o == null) {
            return o;
        }
        try {
            Node xml = null;
            for (Method m : o.getClass().getMethods()) {
                if (m.getParameterCount() == 0 && m.getReturnType().equals(Node.class)) {
                    xml = (Node) m.invoke(o);
                }
            }
            if (!(xml instanceof Element)) {
                System.err.println("[CustomEntryLoader] XML of " + o.getClass().getName() + " not found");
                return o;
            }
            Element copy = (Element) xml.cloneNode(true);
            addRegistryEEIDs(copy);
            for (Method m : o.getClass().getMethods()) {
                if (m.getReturnType().equals(Void.TYPE) && Arrays.equals(m.getParameterTypes(), new Class[]{Node.class})) {
                    m.invoke(o, copy);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return o;
    }

    /**
     * @return the EEID of our own object that an element references by name (in the given attribute), or null
     */
    private static String getRegistryEEIDByName(Element element, String attr) {
        switch (element.getTagName()) {
            case "sonderfertigkeit":
            case "verbilligtesonderfertigkeit":
                return attr.equals("eeid") ? getRegistry().getSonderfertigkeitEEID(element.getAttribute("name")) : null;
            case "zauber":
                if (attr.equals("eeid")) {
                    return getRegistry().getZauberEEID(element.getAttribute("name"));
                } else if (attr.equals("repraesentationeeid")) {
                    return getRegistry().getEEID(ExtensionRegistry.REPRAESENTATION, element.getAttribute("repraesentation"));
                }
                return null;
            case "vorteil":
                return attr.equals("valueeeid") ? getRegistry().getZauberEEID(element.getAttribute("value")) : null;
            case "auswahl":
                // SF: <auswahl name="...">, verbilligte SF: <auswahl auswahl="...">
                String name = element.getAttribute("name");
                return attr.equals("eeid") ? getZauberOrSFEEID(name.isEmpty() ? element.getAttribute("auswahl") : name) : null;
            case "wahl":
                return attr.equals("eeid") ? getZauberOrSFEEID(element.getAttribute("value")) : null;
            default:
                return null;
        }
    }

    /**
     * For selections that can be a Zauber or a SF. If both exist with that name, we can't tell which one is meant: null.
     */
    private static String getZauberOrSFEEID(String name) {
        String zauber = getRegistry().getZauberEEID(name);
        String sf = getRegistry().getSonderfertigkeitEEID(name);
        if (zauber != null && sf != null) {
            return null;
        }
        return zauber != null ? zauber : sf;
    }

    /**
     * Sets eeid/valueeeid on all elements below root that reference one of our own objects by name.
     */
    private static void addRegistryEEIDs(Element root) {
        for (Element element : elements(root.getElementsByTagName("*"))) {
            for (String attr : new String[]{"eeid", "valueeeid", "repraesentationeeid"}) {
                String eeid = getRegistryEEIDByName(element, attr);
                if (eeid != null) {
                    element.setAttribute(attr, eeid);
                }
            }
        }
    }


    static class HeldenLadeFixer {
        private final boolean interactive;

        private final HashSet<String> replacedEEIDs = new HashSet<>();

        // collected new JSONs, or null if declined. key is "eigenerzauber/Bannbaladin"
        public final HashMap<String, String> jsons = new HashMap<>();

        /**
         * @param interactive ask the user whether to import unknown entries that come with a plugin JSON
         */
        HeldenLadeFixer(boolean interactive) {
            this.interactive = interactive && !System.getProperty("disableimport", "false").equals("true");
        }

        /**
         * Drops all mods we provide ourselves (by name and type, whatever their ID looks like) and all references to them:
         * references to a dropped mod, and references whose name and type match one of our objects. Everything else
         * (e.g. a customentryloader-entry from another installation that we don't have) stays, including its mod.
         *
         * @param root Held or RKP
         * @param mods its mods element, can be null
         */
        public void stripKnownMods(Element root, Element mods) {
            if (mods != null) {
                stripModType(mods, ExtensionRegistry.ZAUBER, "eigenerzauber", "zaubername");
                stripModType(mods, ExtensionRegistry.ZAUBER, "eigenermyranischerzauber", "zaubername");
                stripModType(mods, ExtensionRegistry.SONDERFERTIGKEIT, "eigenesonderfertigkeit", "name");
                stripModType(mods, ExtensionRegistry.SONDERFERTIGKEIT, "eigeneliturgie", "name");
                stripModType(mods, ExtensionRegistry.REPRAESENTATION, "eigenerepraesentation", "name");
            }

            collectEEIDs(root, (element, attr, eeid) -> {
                if (replacedEEIDs.contains(eeid) || getRegistryEEIDByName(element, attr) != null) {
                    element.removeAttribute(attr);
                }
            });
        }

        private void stripModType(Element mods, int registryArt, String tag, String nametag) {
            for (Element e : elements(mods.getElementsByTagName(tag))) {
                String name = getTagValue(e, nametag);
                String key = tag + "/" + name;
                if (getRegistry().getEEID(registryArt, name) != null) {
                    // can be nested (e.g. old RKP with its own mods inside the Held's mods)
                    e.getParentNode().removeChild(e);
                    replacedEEIDs.add(e.getAttribute("id"));
                } else if (interactive && !jsons.containsKey(key)) {
                    Element e2 = getChild(e, "plugin-customentryloader-json");
                    if (e2 != null) {
                        String json = getCDataValue(e2);
                        int result = JOptionPane.showConfirmDialog(
                                null,
                                "Neue eigene Erweiterung \"" + name + "\" im Held gefunden. \nMöchten Sie diese Erweiterung importieren?",
                                "Neue eigene Erweiterung",
                                JOptionPane.YES_NO_OPTION
                        );
                        if (result == JOptionPane.YES_OPTION) {
                            jsons.put(key, json);
                        } else {
                            jsons.put(key, null);
                        }
                    }
                }
            }
        }

        public String newJsonOverview() {
            ArrayList<String> names = new ArrayList<>();
            for (Map.Entry<String, String> entry : jsons.entrySet()) {
                if (entry.getValue() != null) {
                    names.add(" - " + entry.getKey().replaceFirst("/", " / "));
                }
            }
            return String.join("\n", names);
        }


        public void importJsonsToConfigFile(File f) throws IOException {
            Config c = f.exists() ? Loader.load(f.toPath()) : new Config();
            ObjectMapper jsonMapper = Loader.getMapper(Loader.FileType.JSON);

            for (Map.Entry<String, String> entry : jsons.entrySet()) {
                if (entry.getValue() != null) {
                    if (entry.getKey().startsWith("eigenerzauber/")) {
                        c.zauber.add(jsonMapper.readValue(entry.getValue(), ZauberConfig.class));
                    } else if (entry.getKey().startsWith("eigenermyranischerzauber/")) {
                        c.myranor_zauber.add(jsonMapper.readValue(entry.getValue(), MyranorZauberConfig.class));
                    } else if (entry.getKey().startsWith("eigenesonderfertigkeit/") || entry.getKey().startsWith("eigeneliturgie/")) {
                        c.sonderfertigkeiten.add(jsonMapper.readValue(entry.getValue(), SonderfertigkeitConfig.class));
                    } else if (entry.getKey().startsWith("eigenerepraesentation/")) {
                        c.repraesentationen.add(jsonMapper.readValue(entry.getValue(), RepraesentationConfig.class));
                    }
                }
            }

            ObjectMapper yamlMapper = Loader.getMapper(Loader.FileType.YAML);
            Files.write(f.toPath(), yamlMapper.writeValueAsBytes(c));
        }
    }

    private static String getTagValue(Element e, String tagName) {
        Element child = getChild(e, tagName);
        return child != null ? child.getAttribute("value") : null;
    }

    private static String getCDataValue(Element e) {
        NodeList nl = e.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n.getNodeType() == Node.CDATA_SECTION_NODE || n.getNodeType() == Node.TEXT_NODE) {
                return n.getNodeValue();
            }
        }
        return null;
    }

    private static Element getChild(Element e, String tagName) {
        NodeList nl = e.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && n.getNodeName().equals(tagName)) {
                return (Element) n;
            }
        }
        return null;
    }

    private static ArrayList<Element> elements(NodeList nl) {
        ArrayList<Element> result = new ArrayList<>();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE) {
                result.add((Element) n);
            }
        }
        return result;
    }

    private interface EEIDCollector {
        void collect(Element element, String attr, String eeid);
    }

    /**
     * Calls the collector for every eeid/valueeeid attribute in the subtree (root excluded).
     * All tags are checked: Helden writes eeids not only on zauber/vorteil/sonderfertigkeit, but also on
     * verbilligtesonderfertigkeit, talent, auswahl, wahl, ...
     */
    private static void collectEEIDs(Element held, EEIDCollector collector) {
        for (Element element : elements(held.getElementsByTagName("*"))) {
            for (String attr : new String[]{"eeid", "valueeeid", "repraesentationeeid"}) {
                String eeid = element.getAttribute(attr);
                if (eeid != null && !eeid.isEmpty()) {
                    collector.collect(element, attr, eeid);
                }
            }
        }
    }


    private static void debugPrintXmlNode(Node node) {
        try {
            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");

            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(node), new StreamResult(writer));
            System.out.println(writer.toString());
        } catch (Exception e) {
            System.out.println("Failed to print XML node: " + e.getMessage());
        }
    }
}
