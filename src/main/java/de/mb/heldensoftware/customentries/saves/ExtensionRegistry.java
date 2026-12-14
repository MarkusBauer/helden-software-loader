package de.mb.heldensoftware.customentries.saves;

import com.fasterxml.jackson.core.JsonProcessingException;
import de.mb.heldensoftware.customentries.EntryCreator;
import de.mb.heldensoftware.customentries.config.*;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.lang.reflect.InvocationTargetException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;

public class ExtensionRegistry {

    public static final int ZAUBER = 0;
    public static final int SONDERFERTIGKEIT = 1;
    public static final int REPRAESENTATION = 2;

    private HashMap<String, String>[] nameToEEID = new HashMap[]{
            new HashMap<>(),
            new HashMap<>(),
            new HashMap<>()
    };
    private final HashMap<String, Element> eeidToXML = new HashMap<>();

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

    private Element createCustomElement(String tagName, String attr, String value) {
        Element element = doc.createElement(tagName);
        element.setAttribute(attr, value);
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

    private static String md5(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            return String.format("%032x", new BigInteger(1, digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every JRE must support MD5
        }
    }

    private Element createEigenesElement(String tagName, Object config) {
        return createEigenesElement(tagName, config, true);
    }

    private Element createEigenesElement(String tagName, Object config, boolean includeJson) {
        Element mod = doc.createElement(tagName);
        try {
            String json = Loader.getMapper(Loader.FileType.JSON).writer().writeValueAsString(config);
            if (includeJson) {
                mod.appendChild(createCdataElement("plugin-customentryloader-json", json));
            }
            String eeid = "customentryloader-" + tagName + "-" + md5(json);
            mod.setAttribute("id", eeid);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }

        mod.appendChild(createTextElement("beschreibung", ""));
        mod.appendChild(createValueElement("urheber", "Custom Entry Loader Plugin"));
        mod.appendChild(createValueElement("kontakt", ""));

        return mod;
    }

    public void addZauber(ZauberConfig zauber, EntryCreator.ZauberWrapper zw) {
        Element mod = createEigenesElement("eigenerzauber", zauber);
        String eeid = mod.getAttribute("id");
        nameToEEID[ZAUBER].put(zw.name, eeid);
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

        eeidToXML.put(eeid, mod);
    }

    public void addMyranischerZauber(MyranorZauberConfig zauber, EntryCreator.ZauberWrapper zw) {
        Element mod = createEigenesElement("eigenermyranischerzauber", zauber);
        String eeid = mod.getAttribute("id");
        nameToEEID[ZAUBER].put(zw.name, eeid);
        try {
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

        } catch (InvocationTargetException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }

        eeidToXML.put(eeid, mod);
    }

    public void addSF(SonderfertigkeitConfig sf, int kategorie) {
        Element mod = createEigenesElement("eigenesonderfertigkeit", sf);
        String eeid = mod.getAttribute("id");
        nameToEEID[SONDERFERTIGKEIT].put(sf.name, eeid);
        mod.setAttribute("id", eeid);
        mod.appendChild(createValueElement("name", sf.name));
        mod.appendChild(createValueElement("kat", "" + kategorie));
        mod.appendChild(createValueElement("kosten", "" + sf.kosten));
        if (sf.isFreitextVariante()) {
            mod.appendChild(createValueElement("freitext", "" + sf.isFreitextVariante()));

        } else if (!sf.varianten.isEmpty()) {
            Element auswahlen = doc.createElement("auswahlen");
            for (SonderfertigkeitConfig.SFVariante variante : sf.varianten) {
                Element auswahl = doc.createElement("auswahl");
                auswahl.setAttribute("name", variante.name);
                if (variante.kosten != null) {
                    auswahl.setAttribute("kosten", "" + variante.kosten);
                }
                auswahlen.appendChild(auswahl);
            }
            mod.appendChild(auswahlen);
        }

        eeidToXML.put(eeid, mod);
    }

    public void addLiturgieSF(SonderfertigkeitConfig sf) {
        Element mod = createEigenesElement("eigeneliturgie", sf);
        String eeid = mod.getAttribute("id");
        nameToEEID[SONDERFERTIGKEIT].put(sf.name, eeid);
        mod.setAttribute("id", eeid);
        mod.appendChild(createValueElement("name", sf.name));
        mod.appendChild(createValueElement("grad", "" + sf.grad));
        mod.appendChild(createValueElement("allgemein", "false"));

        eeidToXML.put(eeid, mod);
    }

    /**
     * Dummy SF = SF without JSON that can't be imported, because it's part of something else (e.g., a Repräsentation)
     */
    public void addDummySF(SonderfertigkeitConfig sf, int kategorie) {
        Element mod = createEigenesElement("eigenesonderfertigkeit", sf, false);
        String eeid = mod.getAttribute("id");
        nameToEEID[SONDERFERTIGKEIT].put(sf.name, eeid);
        mod.setAttribute("id", eeid);
        mod.appendChild(createValueElement("name", sf.name));
        mod.appendChild(createValueElement("kat", "" + kategorie));
        mod.appendChild(createValueElement("kosten", "" + sf.kosten));
        eeidToXML.put(eeid, mod);
    }

    public void addRepraesentation(RepraesentationConfig cfg, SonderfertigkeitConfig dummySF, SonderfertigkeitConfig dummyRkSf) {
        Element mod = createEigenesElement("eigenerepraesentation", cfg);
        String eeid = mod.getAttribute("id");
        nameToEEID[REPRAESENTATION].put(cfg.name, eeid);
        mod.setAttribute("id", eeid);
        mod.appendChild(createValueElement("name", cfg.name));
        mod.appendChild(createValueElement("abkuerzung", cfg.abkuerzung));
        mod.appendChild(createCustomElement("sf", "eeid", getSonderfertigkeitEEID(dummySF.name)));
        if (dummyRkSf != null) {
            mod.appendChild(createCustomElement("rk", "eeid", getSonderfertigkeitEEID(dummyRkSf.name)));
        }

        eeidToXML.put(eeid, mod);
    }

    public String getEEID(int what, String name) {
        return (name == null || name.isEmpty()) ? null : nameToEEID[what].get(name);
    }

    public String getZauberEEID(String name) {
        return getEEID(ZAUBER, name);
    }

    public String getSonderfertigkeitEEID(String name) {
        return getEEID(SONDERFERTIGKEIT, name);
    }

    public Element getXML(String eeid) {
        return eeidToXML.get(eeid);
    }
}
