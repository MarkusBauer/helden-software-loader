package de.mb.heldensoftware.customentries;

import org.w3c.dom.Element;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.lang.reflect.InvocationTargetException;

public class NewTalentDialog extends JDialog {
	private JPanel contentPane;
	private JButton buttonOK;
	private JButton buttonCancel;
	private JTextField textTalentName;
	private JTextField textTalentAbkuerzung;
	private JComboBox comboProbe1;
	private JComboBox comboProbe2;
	private JComboBox comboProbe3;
	private JComboBox comboKategorie;
	private JComboBox comboArt;
	private JComboBox comboSprachFamilie;
	private JSpinner spinnerSprachKomplex;
	private JTextField textBehinderung;
	private JSpinner spinnerBehinderung;
	private JCheckBox checkParadeMoeglich;
	private JCheckBox checkBeidhaendigMoeglich;
	private JLabel lblProbe;
	private JLabel lblBehinderungStr;
	private JLabel lblBehinderungInt;
	private JLabel lblSprachFamilie;
	private JLabel lblSprachKomplex;
	private JPanel paneFields;
	private JLabel lblTalentname;
	private JSpinner spinnerStartwert;
	private JLabel lblKategorie;
	private JLabel lblTalentAbkuerzung;

	public NewTalentDialog() {
		this(null);
	}

	public NewTalentDialog(JFrame frame) {
		super(frame, "Neues Talent hinzufügen");
		if (frame != null) setLocationRelativeTo(frame);
		buildUI();
		setContentPane(contentPane);
		setModal(true);
		getRootPane().setDefaultButton(buttonOK);

		buttonOK.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				onOK();
			}
		});

		buttonCancel.addActionListener(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				onCancel();
			}
		});

		// call onCancel() when cross is clicked
		setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
		addWindowListener(new WindowAdapter() {
			public void windowClosing(WindowEvent e) {
				onCancel();
			}
		});

		// call onCancel() on ESCAPE
		contentPane.registerKeyboardAction(new ActionListener() {
			public void actionPerformed(ActionEvent e) {
				onCancel();
			}
		}, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);

		initComponents();

		try {
			initModels();
		} catch (Exception e) {
			ErrorHandler.handleException(e);
		}

		onTalentArtChanged();
	}

	private void initComponents() {
		spinnerSprachKomplex.setModel(new SpinnerNumberModel(18, 1, 99, 1));
		spinnerBehinderung.setModel(new SpinnerNumberModel(2, 0, 99, 1));
		spinnerStartwert.setModel(new SpinnerNumberModel(0, -10, 99, 1));
		comboArt.addActionListener(new ActionListener() {
			@Override
			public void actionPerformed(ActionEvent e) {
				onTalentArtChanged();
			}
		});

		// Force initial size to fit all components
		int col1Width = lblSprachKomplex.getPreferredSize().width + 5;
		lblTalentname.setPreferredSize(new Dimension(col1Width, lblTalentname.getPreferredSize().height));
		Dimension d = contentPane.getPreferredSize();
		contentPane.setPreferredSize(new Dimension(d.width, d.height));
	}

	private void initModels() throws IllegalAccessException, InvocationTargetException {
		EntryCreator ec = EntryCreator.getInstance();
		// Probe / Eigenschaft
		for (String s : new String[]{"MU", "KL", "IN", "CH", "FF", "GE", "KO", "KK", "**"}) {
			Object o = ec.alleEigenschaften.get(s);
			comboProbe1.addItem(o);
			comboProbe2.addItem(o);
			comboProbe3.addItem(o);
		}
		// Kategorien A-H
		for (Object o : ec.alleKategorien.values()) {
			comboKategorie.addItem(o);
		}
		// Arten
		for (Object o : ec.getAllStaticInstances(ec.TalentArtType)) {
			boolean b = ((Boolean) ec.talentArtIsPrimitive.invoke(o)).booleanValue();
			if ((b && !o.toString().equals("Kampf")) || o.toString().equals("Gaben") || o.toString().equals("Schwarze Gabe") || o.toString().equals("Nahkampf") || o.toString().equals("Fernkampf"))
				comboArt.addItem(o); // "Kampf" is not importable, "Nahkampf"/"Fernkampf" is broken
		}
		// Sprachfamilien
		for (String s : ec.getAllStringConstants(ec.SprachFamilieType)) {
			comboSprachFamilie.addItem(s);
		}
	}

	private void onTalentArtChanged() {
		// Get information about talent
		String art = comboArt.getSelectedItem().toString();
		boolean isKampf = art.equals("Kampf") || art.equals("Nahkampf") || art.equals("Fernkampf");
		boolean isKoerper = art.equals("Körperlich");
		boolean isSprache = art.equals("Sprachen");
		boolean isSpracheSchrift = isSprache || art.equals("Schriften");
		boolean isRK = art.equals("Ritualkenntnis");
		boolean isF = art.equals("Liturgiekenntnis") || art.equals("Gaben") || art.equals("Schwarze Gabe");

		// Probe
		comboProbe1.setEnabled(!isKampf && !isSpracheSchrift);
		comboProbe2.setEnabled(!isKampf && !isSpracheSchrift);
		comboProbe3.setEnabled(!isKampf && !isSpracheSchrift);
		lblProbe.setEnabled(!isKampf && !isSpracheSchrift);
		if (isKampf) {
			comboProbe1.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("GE"));
			comboProbe2.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get(art.equals("Fernkampf") ? "FF" : "GE"));
			comboProbe3.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("KK"));
		} else if (isSprache) {
			comboProbe1.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("KL"));
			comboProbe2.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("IN"));
			comboProbe3.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("CH"));
		} else if (isSpracheSchrift) {
			comboProbe1.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("KL"));
			comboProbe2.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("KL"));
			comboProbe3.setSelectedItem(EntryCreator.getInstance().alleEigenschaften.get("FF"));
		}

		// Abkürzung
		lblTalentAbkuerzung.setVisible(isKampf);
		textTalentAbkuerzung.setVisible(isKampf);

		// Steigerung
		comboKategorie.setEnabled(isKampf || isSpracheSchrift);
		lblKategorie.setEnabled(isKampf || isSpracheSchrift);
		if (!isKampf && !isSpracheSchrift) {
			comboKategorie.setSelectedItem(EntryCreator.getInstance().alleKategorien.get(isKoerper ? "D" : isRK ? "E" : isF ? "F" : "B"));
		}

		// Sprachen
		lblSprachFamilie.setVisible(isSprache);
		comboSprachFamilie.setVisible(isSprache);
		lblSprachKomplex.setVisible(isSpracheSchrift);
		spinnerSprachKomplex.setVisible(isSpracheSchrift);

		// Behinderung
		lblBehinderungStr.setVisible(isKoerper);
		textBehinderung.setVisible(isKoerper);
		lblBehinderungInt.setVisible(isKampf);
		spinnerBehinderung.setVisible(isKampf);

		// Parade/BHK
		checkParadeMoeglich.setVisible(art.equals("Nahkampf"));
		checkBeidhaendigMoeglich.setVisible(art.equals("Nahkampf"));
	}


	private void onOK() {
		// Cleanup
		try {
			sanitizeInput();
		} catch (IllegalArgumentException e) {
			JOptionPane.showMessageDialog(this, e.getMessage(), "Fehler", JOptionPane.ERROR_MESSAGE);
			return;
		}

		// Sicher?
		if (JOptionPane.showConfirmDialog(this, "Möchten sie dieses Talent wirklich hinzufügen? Diese Aktion kann nicht rückgängig gemacht werden.", "Talent hinzufügen", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
			return;

		try {
			Object talent = createTalentInstance();
			System.out.println(talent);
			if (newTalentCallback != null) {
				newTalentCallback.talentCreated(talent, (Integer) spinnerStartwert.getValue());
			}
		} catch (Exception e) {
			ErrorHandler.handleException(e);
		}


		dispose();
	}

	private void sanitizeInput() {
		String name = textTalentName.getText().trim();
		if (name.isEmpty()) {
			throw new IllegalArgumentException("Bitte einen Talentnamen eingeben!");
		}
		if (textTalentAbkuerzung.getText().isEmpty()) {
			if (name.startsWith("Sprachen kennen")) name = name.substring(16);
			if (name.startsWith("Lesen/Schreiben")) name = name.substring(16);
			textTalentAbkuerzung.setText(name);
		}
		if (comboArt.getSelectedItem().toString().equals("Sprachen")) {
			if (!name.startsWith("Sprachen kennen")) {
				name = "Sprachen kennen " + name;
				textTalentName.setText(name);
			}
		}
		if (comboArt.getSelectedItem().toString().equals("Schriften")) {
			if (!name.startsWith("Lesen/Schreiben")) {
				name = "Lesen/Schreiben " + name;
				textTalentName.setText(name);
			}
		}
		if (EntryCreator.getInstance().talentExists(name)) {
			throw new IllegalArgumentException("Talent \"" + name + "\" existiert bereits!");
		}
		textBehinderung.setText(textBehinderung.getText().replace(" ", ""));
	}

	private Object createTalentInstance() throws IllegalAccessException, InvocationTargetException, InstantiationException {
		// Get information about talent
		String art = comboArt.getSelectedItem().toString();
		boolean isKampf = art.equals("Kampf") || art.equals("Nahkampf") || art.equals("Fernkampf");
		boolean isKoerper = art.equals("Körperlich");
		boolean isSprache = art.equals("Sprachen");
		boolean isSpracheSchrift = isSprache || art.equals("Schriften");

		XmlEntryCreator xmlec = XmlEntryCreator.getInstance();
		Element xmlnode = xmlec.createBasicTalentNode(textTalentName.getText().trim(), comboArt.getSelectedItem().toString(),
				textTalentAbkuerzung.getText(), comboKategorie.getSelectedItem().toString(),
				comboProbe1.getSelectedItem(), comboProbe2.getSelectedItem(), comboProbe3.getSelectedItem(),
				"", "CustomEntryLoader Plugin", "");

		if (isKampf) {
			xmlec.setTalentBehinderung(xmlnode, -Math.abs((Integer) spinnerBehinderung.getValue()));
			xmlec.setTalentParade(xmlnode, art.equals("Nahkampf") && checkParadeMoeglich.isSelected());
			xmlec.setBeidhaendigerKampf(xmlnode, art.equals("Nahkampf") && checkBeidhaendigMoeglich.isSelected());
		} else if (isSpracheSchrift) {
			xmlec.setTalentKomplexitaet(xmlnode, (Integer) spinnerSprachKomplex.getValue());
			if (isSprache) {
				xmlec.setTalentSprachfamilie(xmlnode, comboSprachFamilie.getSelectedItem().toString());
			}
		} else if (isKoerper) {
			xmlec.setTalentBehinderung(xmlnode, textBehinderung.getText());
		}
		return xmlec.talentNodeToObject(xmlnode);
	}


	private void onCancel() {
		// add your code here if necessary
		dispose();
	}

	private void buildUI() {
		// Buttons (same size, right-aligned)
		buttonOK = new JButton("OK");
		buttonCancel = new JButton("Cancel");
		JPanel paneButtons = new JPanel(new GridLayout(1, 2, 5, 0));
		paneButtons.add(buttonOK);
		paneButtons.add(buttonCancel);

		// Input fields
		paneFields = new JPanel(new GridBagLayout());
		int row = 0;

		JLabel lblInfo = new JLabel("Eigene Talente kosten keine AP, und können nach Aktivierung nicht mehr geändert werden.");
		paneFields.add(lblInfo, gbc(0, row++, 4, GridBagConstraints.NONE));

		comboArt = new JComboBox();
		comboArt.setActionCommand("TalentArtChanged");
		addRow(row++, new JLabel("Talentart"), comboArt);

		lblTalentname = new JLabel("Talentname");
		textTalentName = new JTextField(15);
		addRow(row++, lblTalentname, textTalentName);

		lblTalentAbkuerzung = new JLabel("(Abkürzung)");
		textTalentAbkuerzung = new JTextField(15);
		addRow(row++, lblTalentAbkuerzung, textTalentAbkuerzung);

		spinnerStartwert = new JSpinner();
		addRow(row++, new JLabel("Startwert"), spinnerStartwert);

		lblProbe = new JLabel("Probe");
		comboProbe1 = new JComboBox();
		comboProbe2 = new JComboBox();
		comboProbe3 = new JComboBox();
		paneFields.add(lblProbe, gbc(0, row, 1, GridBagConstraints.NONE));
		paneFields.add(comboProbe1, gbc(1, row, 1, GridBagConstraints.HORIZONTAL));
		paneFields.add(comboProbe2, gbc(2, row, 1, GridBagConstraints.HORIZONTAL));
		paneFields.add(comboProbe3, gbc(3, row, 1, GridBagConstraints.HORIZONTAL));
		row++;

		lblKategorie = new JLabel("Kategorie");
		comboKategorie = new JComboBox();
		addRow(row++, lblKategorie, comboKategorie);

		String behinderungTooltip = "Beispielsweise \"BE\", \"BEx2\", \"BE-2\", ...";
		lblBehinderungStr = new JLabel("Behinderung");
		lblBehinderungStr.setToolTipText(behinderungTooltip);
		textBehinderung = new JTextField(15);
		textBehinderung.setToolTipText(behinderungTooltip);
		addRow(row++, lblBehinderungStr, textBehinderung);

		lblSprachFamilie = new JLabel("Sprachfamilie");
		comboSprachFamilie = new JComboBox();
		addRow(row++, lblSprachFamilie, comboSprachFamilie);

		lblSprachKomplex = new JLabel("Sprach-Komplexität");
		spinnerSprachKomplex = new JSpinner();
		addRow(row++, lblSprachKomplex, spinnerSprachKomplex);

		lblBehinderungInt = new JLabel("Behinderung");
		spinnerBehinderung = new JSpinner();
		addRow(row++, lblBehinderungInt, spinnerBehinderung);

		checkParadeMoeglich = new JCheckBox("Parade möglich");
		paneFields.add(checkParadeMoeglich, gbc(1, row++, 3, GridBagConstraints.NONE));

		checkBeidhaendigMoeglich = new JCheckBox("Beidhändiger Kampf möglich");
		paneFields.add(checkBeidhaendigMoeglich, gbc(1, row++, 3, GridBagConstraints.NONE));

		// Vertical filler: pushes all rows to the top
		GridBagConstraints c = gbc(0, row, 4, GridBagConstraints.VERTICAL);
		c.weighty = 1.0;
		paneFields.add(Box.createGlue(), c);

		// Content pane: fields on top, buttons at the bottom right
		contentPane = new JPanel(new GridBagLayout());
		contentPane.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		c = gbc(0, 0, 1, GridBagConstraints.BOTH);
		c.weightx = 1.0;
		c.weighty = 1.0;
		contentPane.add(paneFields, c);
		c = gbc(0, 1, 1, GridBagConstraints.NONE);
		c.anchor = GridBagConstraints.EAST;
		c.insets = new Insets(5, 0, 0, 0);
		contentPane.add(paneButtons, c);
	}

	/**
	 * Adds a label in the first column and a component spanning the remaining three columns.
	 */
	private void addRow(int row, JComponent label, JComponent field) {
		paneFields.add(label, gbc(0, row, 1, GridBagConstraints.NONE));
		paneFields.add(field, gbc(1, row, 3, GridBagConstraints.HORIZONTAL));
	}

	private static GridBagConstraints gbc(int x, int y, int width, int fill) {
		GridBagConstraints c = new GridBagConstraints();
		c.gridx = x;
		c.gridy = y;
		c.gridwidth = width;
		c.fill = fill;
		c.anchor = GridBagConstraints.WEST;
		// Field columns share extra horizontal space, the label column stays at its preferred width
		c.weightx = x == 0 && width == 1 ? 0.0 : 1.0;
		c.insets = new Insets(2, x == 0 ? 0 : 5, 2, 0);
		return c;
	}


	public static interface TalentCallback {
		public void talentCreated(Object talent, int value);
	}


	private TalentCallback newTalentCallback = null;

	public TalentCallback getNewTalentCallback() {
		return newTalentCallback;
	}

	public void setNewTalentCallback(TalentCallback newTalentCallback) {
		this.newTalentCallback = newTalentCallback;
	}


	public static void main(String[] args) {
		NewTalentDialog dialog = new NewTalentDialog(null);
		dialog.pack();
		dialog.setVisible(true);
		System.exit(0);
	}
}
