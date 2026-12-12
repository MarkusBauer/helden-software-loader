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
import java.nio.file.Files;
import java.util.*;

public class XmlFormatPatches {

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
                    (sig) -> sig.startsWith("(Lorg/w3c/dom/Document;"),
                    new InstrumentationEngine.MethodArgumentModifier(XmlFormatPatches.class.getMethod("beforeLadeHelden", Document.class), 1)
            ));
            inst3.patchClass();

            InstrumentationEngine inst4 = new InstrumentationEngine("helden.framework.held.persistenz.ModsDatenParser");
            if (Version.versionStringToNummer(Version.getVersion()) < Version.versionStringToNummer("5.6.0")) {
                // fix a but in pre-5.6.0
                inst4.addMethodInstrumentation("einlesenTalent",
                        new InstrumentationEngine.MethodResultAModifier(ModsDatenParserBugPatcher.class, "afterEinlesenTalent", "Ljava/lang/Object")
                );
            }
            inst4.addMethodInstrumentation("einlesenRKPVariante",
                    new InstrumentationEngine.MethodArgumentModifier(XmlFormatPatches.class.getMethod("beforeEinlesenRKPVariante", Node.class), 1)
            );
            inst4.patchClass();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }


    public static Element afterGetSFElement(Element result) {
        String sfEEId = getRegistry().getSonderfertigkeitEEID(result.getAttribute("name"));
        if (sfEEId != null) {
            result.setAttribute("eeid", sfEEId);
        }

        // <zauber name="..."> => <zauber name="..." eeid="...">
        for (Element zauber : elements(result.getElementsByTagName("zauber"))) {
            String eeid = getRegistry().getZauberEEID(zauber.getAttribute("name"));
            if (eeid != null) {
                zauber.setAttribute("eeid", eeid);
            }
        }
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
        String eeid = getRegistry().getZauberEEID(result.getAttribute("name"));
        if (eeid != null) {
            result.setAttribute("eeid", eeid);
        }
        return result;
    }


    public static Document afterHeldenXMLDocument(Document result) {
        for (Element held : elements(result.getElementsByTagName("held"))) {
            Element mods = (Element) held.getElementsByTagName("mods").item(0);
            addModsToHeld(held, mods);
        }
        dropSignatures(result);
        SigTool.getInstance().sign(result);
        return result;
    }

    private static void addModsToHeld(Element held, Element mods) {
        HashSet<String> usedEEIDs = new HashSet<>();

        collectEEIDs(held, (element, attr, eeid) -> {
            Element mod = getRegistry().getXML(eeid);
            if (mod != null && !usedEEIDs.contains(eeid)) {
                mods.insertBefore(mods.getOwnerDocument().importNode(mod, true), mods.getFirstChild());
                usedEEIDs.add(eeid);
            }
        });

        sortModsChildren(mods);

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
            case "eigenerzauber":
            case "eigenermyranischerzauber":
                return 2;
            case "eigeneformel":
                return 3;
            case "eigenervorteil":
                return 4;
            default:
                return 5;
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
        HeldenLadeFixer fixer = new HeldenLadeFixer();

        for (Element held : elements(doc.getElementsByTagName("held"))) {
            Element mods = (Element) held.getElementsByTagName("mods").item(0);
            if (mods != null) {
                fixer.stripKnownModsFromHeld(held, mods);
            }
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


    public static Node beforeEinlesenRKPVariante(Node n) {
        // strip all customentryloader-EEIDs from the XML
        collectEEIDs((Element) n, (e, attr, value) -> {
            if (value.startsWith("customentryloader-")) {
                e.removeAttribute(attr);
            }
        });
        return n;
    }


    static class HeldenLadeFixer {
        private final HashSet<String> replacedEEIDs = new HashSet<>();

        // collected new JSONs, or null if declined. key is "eigenerzauber/Bannbaladin"
        public final HashMap<String, String> jsons = new HashMap<>();

        public void stripKnownModsFromHeld(Element held, Element mods) {

            // Strip mods
            stripModType(mods, ExtensionRegistry.ZAUBER, "eigenerzauber", "zaubername");
            stripModType(mods, ExtensionRegistry.ZAUBER, "eigenermyranischerzauber", "zaubername");
            stripModType(mods, ExtensionRegistry.SONDERFERTIGKEIT, "eigenesonderfertigkeit", "name");
            stripModType(mods, ExtensionRegistry.SONDERFERTIGKEIT, "eigeneliturgie", "name");

            // Strip the EEIDs
            collectEEIDs(held, (element, attr, eeid) -> {
                if (replacedEEIDs.contains(eeid)) {
                    element.removeAttribute(attr);
                }
            });
        }

        private void stripModType(Element mods, int registryArt, String tag, String nametag) {
            for (Element e : elements(mods.getElementsByTagName(tag))) {
                String name = getTagValue(e, nametag);
                String key = tag + "/" + name;
                if (getRegistry().getEEID(registryArt, name) != null) {
                    mods.removeChild(e);
                    replacedEEIDs.add(e.getAttribute("id"));
                } else if (!jsons.containsKey(key)) {
                    Element e2 = getChild(e, "plugin-customentryloader-json");
                    if (e2 != null) {
                        String json = getCDataValue(e2);
                        // TOOD import the json?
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

    private static void collectEEIDs(Element held, EEIDCollector collector) {
        for (String tag : new String[]{"zauber", "vorteil", "sonderfertigkeit"}) {
            for (Element element : elements(held.getElementsByTagName(tag))) {
                for (String attr : new String[]{"eeid", "valueeeid"}) {
                    String eeid = element.getAttribute(attr);
                    if (eeid != null && !eeid.isEmpty()) {
                        collector.collect(element, attr, eeid);
                    }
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
