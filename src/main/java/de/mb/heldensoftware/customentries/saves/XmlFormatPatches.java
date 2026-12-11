package de.mb.heldensoftware.customentries.saves;

import de.mb.heldensoftware.customentries.InstrumentationEngine;
import helden.framework.held.persistenz.SigTool;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.util.ArrayList;
import java.util.HashSet;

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

        NodeList nl = doc.getElementsByTagName("held");
        for (int i = 0; i < nl.getLength(); i++) {
            Element held = (Element) nl.item(i);
            Element mods = (Element) held.getElementsByTagName("mods").item(0);
            if (mods != null) {
                stripKnownModsFromHeld(held, mods);
            }
        }

        // nosig stays nosig, failed stays failed, but ok might turn to failed => any change here was "OK" => "FAILED"
        if (originalStatus != SigTool.getInstance().verify(doc)) {
            dropSignatures(doc);
            SigTool.getInstance().sign(doc);
        }
        return doc;
    }

    private static void stripKnownModsFromHeld(Element held, Element mods) {
        HashSet<String> replacedEEIDs = new HashSet<>();

        // Strip mods
        stripModType(mods, replacedEEIDs, "eigenerzauber", "zaubername");
        stripModType(mods, replacedEEIDs, "eigenermyranischerzauber", "zaubername");

        // Strip the EEIDs
        collectEEIDs(held, (element, attr, eeid) -> {
            if (replacedEEIDs.contains(eeid)) {
                element.removeAttribute(attr);
            }
        });
    }

    private static void stripModType(Element mods, HashSet<String> replacedEEIDs, String tag, String nametag) {
        NodeList nl = mods.getElementsByTagName(tag);
        for (int i = 0; i < nl.getLength(); i++) {
            Element e = (Element) nl.item(i);
            String name = getTagValue(e, nametag);
            if (getRegistry().getZauberEEID(name) != null) {
                mods.removeChild(e);
                replacedEEIDs.add(e.getAttribute("id"));
            }
        }
    }

    private static String getTagValue(Element e, String tagName) {
        NodeList nl = e.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && n.getNodeName().equals(tagName)) {
                return ((Element) n).getAttribute("value");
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
