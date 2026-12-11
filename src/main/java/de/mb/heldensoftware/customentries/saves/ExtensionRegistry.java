package de.mb.heldensoftware.customentries.saves;

import com.fasterxml.jackson.core.JsonProcessingException;
import de.mb.heldensoftware.customentries.EntryCreator;
import de.mb.heldensoftware.customentries.config.Loader;
import de.mb.heldensoftware.customentries.config.MyranorZauberConfig;
import de.mb.heldensoftware.customentries.config.ZauberConfig;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.UUID;

public class ExtensionRegistry {

    private HashMap<String, String> zauberToEEId = new HashMap<>();
    private HashMap<String, Element> eeidToXML = new HashMap<>();

    private final Document doc = newDoc();

    private static Document newDoc() {
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        } catch (ParserConfigurationException e) {
            throw new RuntimeException(e);
        }
    }

    private Element createNameElement(String tagName, String name) {
        Element element = doc.createElement(tagName);
        element.setAttribute("name", name);
        return element;
    }

    private Element createValueElement(String tagName, String value) {
        Element element = doc.createElement(tagName);
        element.setAttribute("value", value);
        return element;
    }

    private Element createTextElement(String tagName, String text) {
        Element element = doc.createElement(tagName);
        element.setTextContent(text);
        return element;
    }

    private Element createCdataElement(String tagName, String text) {
        Element element = doc.createElement(tagName);
        element.appendChild(doc.createCDATASection(text));
        return element;
    }

    public void addZauber(ZauberConfig zauber, EntryCreator.ZauberWrapper zw) {
        String eeid = "customentryloader-zauber-" + UUID.randomUUID();
        zauberToEEId.put(zw.name, eeid);

        Element mod = doc.createElement("eigenerzauber");
        mod.setAttribute("id", eeid);
        try {
            String json = Loader.getMapper(Loader.FileType.JSON).writer().writeValueAsString(zauber);
            mod.appendChild(createCdataElement("plugin-customentryloader-json", json));
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }

        mod.appendChild(createValueElement("zaubername", zw.name));
        mod.appendChild(createValueElement("kat", zauber.kategorie));
        EntryCreator.Probe probe = new EntryCreator.Probe(zauber.probe);
        mod.appendChild(createValueElement("probe1", probe.getForXml(1)));
        mod.appendChild(createValueElement("probe2", probe.getForXml(2)));
        mod.appendChild(createValueElement("probe3", probe.getForXml(3)));
        mod.appendChild(createValueElement("mod", zauber.mod));
        Element merkmale = doc.createElement("merkmale");
        for (String merkmal : zauber.merkmale) {
            merkmale.appendChild(createNameElement("merkmal", EntryCreator.getInstance().getMerkmal(merkmal).toString()));
        }
        mod.appendChild(merkmale);

        EntryCreator.Quellenangabe quelle = zauber.quelle.isEmpty() ? EntryCreator.Quellenangabe.leereQuelle : new EntryCreator.Quellenangabe(zauber.quelle);
        Element q = doc.createElement("quelle");
        q.setAttribute("buch", quelle.book);
        q.setAttribute("seite", "" + quelle.page);
        mod.appendChild(q);

        Element verbreitungen = doc.createElement("verbreitung");
        for (EntryCreator.Verbreitung v : zw.verbreitungen) {
            Element verbreitung = doc.createElement("zv");
            verbreitung.setAttribute("wo", v.repr1.toString());
            verbreitung.setAttribute("welcherep", v.repr2.toString());
            verbreitung.setAttribute("verbreitung", "" + v.num);
            verbreitungen.appendChild(verbreitung);
        }
        mod.appendChild(verbreitungen);

        Element spezialisierungen = doc.createElement("spezialisierungen");
        for (String spez : zauber.spezialisierungen) {
            spezialisierungen.appendChild(createNameElement("spezialisierung", spez));
        }
        mod.appendChild(spezialisierungen);

        mod.appendChild(createTextElement("beschreibung", ""));
        mod.appendChild(createValueElement("urheber", "Custom Entry Loader Plugin"));
        mod.appendChild(createValueElement("kontakt", ""));

        eeidToXML.put(eeid, mod);
    }

    public void addMyranischerZauber(MyranorZauberConfig zauber, EntryCreator.ZauberWrapper zw) {
        String eeid = "customentryloader-myranischer-zauber-" + UUID.randomUUID();
        zauberToEEId.put(zw.name, eeid);

        Element mod = doc.createElement("eigenermyranischerzauber");
        mod.setAttribute("id", eeid);
        try {
            String json = Loader.getMapper(Loader.FileType.JSON).writer().writeValueAsString(zauber);
            mod.appendChild(createCdataElement("plugin-customentryloader-json", json));

            mod.appendChild(createValueElement("zaubername", zw.name));
            mod.appendChild(createValueElement("kat", zauber.kategorie));
            mod.appendChild(createValueElement("mod", zauber.mod));
            mod.appendChild(createValueElement("merkmal", EntryCreator.getInstance().getMerkmal(zauber.merkmal).toString()));
            mod.appendChild(createValueElement("art", EntryCreator.getInstance().getMyranischeZauberArt(zauber.art).toString()));

            EntryCreator.Quellenangabe quelle = zauber.quelle.isEmpty() ? EntryCreator.Quellenangabe.leereQuelle : new EntryCreator.Quellenangabe(zauber.quelle);
            Element q = doc.createElement("quelle");
            q.setAttribute("buch", quelle.book);
            q.setAttribute("seite", "" + quelle.page);
            mod.appendChild(q);

            Element spezialisierungen = doc.createElement("spezialisierungen");
            for (String spez : zauber.spezialisierungen) {
                spezialisierungen.appendChild(createNameElement("spezialisierung", spez));
            }
            mod.appendChild(spezialisierungen);

            mod.appendChild(createTextElement("beschreibung", ""));
            mod.appendChild(createValueElement("urheber", "Custom Entry Loader Plugin"));
            mod.appendChild(createValueElement("kontakt", ""));

        } catch (JsonProcessingException | InvocationTargetException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }

        eeidToXML.put(eeid, mod);
    }

    public String getZauberEEID(String name) {
        return (name == null || name.isEmpty()) ? null : zauberToEEId.get(name);
    }

    public Element getXML(String eeid) {
        return eeidToXML.get(eeid);
    }
}
