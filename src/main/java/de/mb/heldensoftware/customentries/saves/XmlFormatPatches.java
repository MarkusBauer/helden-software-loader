package de.mb.heldensoftware.customentries.saves;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.mb.heldensoftware.customentries.InstrumentationEngine;
import de.mb.heldensoftware.customentries.config.Config;
import de.mb.heldensoftware.customentries.config.Loader;
import de.mb.heldensoftware.customentries.config.MyranorZauberConfig;
import de.mb.heldensoftware.customentries.config.ZauberConfig;
import helden.framework.Einstellungen;
import helden.framework.held.persistenz.SigTool;
import helden.gui.B.A;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.swing.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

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
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }


    public static Element afterGetSFElement(Element result) {
        // <zauber name="..."> => <zauber name="..." eeid="...">
        NodeList nl = result.getElementsByTagName("zauber");
        for (int i = 0; i < nl.getLength(); i++) {
            Element zauber = (Element) nl.item(i);
            String eeid = getRegistry().getZauberEEID(zauber.getAttribute("name"));
            if (eeid != null) {
                zauber.setAttribute("eeid", eeid);
            }
        }
        return result;
    }

    public static ArrayList<Element> afterGetVorteil(ArrayList<Element> result) {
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
        NodeList nl = result.getElementsByTagName("held");
        for (int i = 0; i < nl.getLength(); i++) {
            Element held = (Element) nl.item(i);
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
    }

    private static void dropSignatures(Document doc) {
        NodeList nl = doc.getElementsByTagName("Signature");
        for (int i = 0; i < nl.getLength(); i++) {
            if (nl.item(i).getParentNode() == doc.getDocumentElement()) {
                nl.item(i).getParentNode().removeChild(nl.item(i));
            }
        }
    }


    public static Document beforeLadeHelden(Document doc) {
        SigTool.VerfiyStatus originalStatus = SigTool.getInstance().verify(doc);
        HeldenLadeFixer fixer = new HeldenLadeFixer();

        NodeList nl = doc.getElementsByTagName("held");
        for (int i = 0; i < nl.getLength(); i++) {
            Element held = (Element) nl.item(i);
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


    static class HeldenLadeFixer {
        private final HashSet<String> replacedEEIDs = new HashSet<>();

        // collected new JSONs, or null if declined. key is "eigenerzauber/Bannbaladin"
        public final HashMap<String, String> jsons = new HashMap<>();

        public void stripKnownModsFromHeld(Element held, Element mods) {

            // Strip mods
            stripModType(mods, "eigenerzauber", "zaubername");
            stripModType(mods, "eigenermyranischerzauber", "zaubername");

            // Strip the EEIDs
            collectEEIDs(held, (element, attr, eeid) -> {
                if (replacedEEIDs.contains(eeid)) {
                    element.removeAttribute(attr);
                }
            });
        }

        private void stripModType(Element mods, String tag, String nametag) {
            NodeList nl = mods.getElementsByTagName(tag);
            for (int i = 0; i < nl.getLength(); i++) {
                Element e = (Element) nl.item(i);
                String name = getTagValue(e, nametag);
                String key = tag + "/" + name;
                if (getRegistry().getZauberEEID(name) != null) {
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

    private interface EEIDCollector {
        void collect(Element element, String attr, String eeid);
    }

    private static void collectEEIDs(Element held, EEIDCollector collector) {
        for (String tag : new String[]{"zauber", "vorteil"}) {
            NodeList nl = held.getElementsByTagName(tag);
            for (int i = 0; i < nl.getLength(); i++) {
                Element element = (Element) nl.item(i);
                for (String attr : new String[]{"eeid", "valueeeid"}) {
                    String eeid = element.getAttribute(attr);
                    if (eeid != null && !eeid.isEmpty()) {
                        collector.collect(element, attr, eeid);
                    }
                }
            }
        }
    }
}
