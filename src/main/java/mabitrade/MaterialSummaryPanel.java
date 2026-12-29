package mabitrade;

import javax.swing.*;
import javax.swing.event.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.util.function.BiConsumer;
import java.util.*;
import java.util.List;

final class MaterialSummaryPanel extends JPanel {
    private final StateManager state;
    private final Runnable changed;
    private final BiConsumer<TradeItem,String> navigate;
    private final JComboBox<String> skills=new JComboBox<>();
    private final JPanel heading = Style.panel(new BorderLayout(0, 5), Style.BG);
    private final JPanel labels = Style.panel(new BorderLayout(0, 5), Style.BG);
    private final JPanel filters = Style.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), Style.BG);
    private final MaterialModel model=new MaterialModel();
    private final JTable table=new JTable(model);
    private final TableRowSorter<MaterialModel> sorter=new TableRowSorter<>(model);
    private final JCheckBox remainingOnly=Style.check("미확보 재료만");
    private final JTextField search=new JTextField(15);
    private final JLabel summaryTitle=Style.label("전체 필요 재료",20,true,Style.INK);
    private final JLabel description=Style.label("선택한 교환 수량을 기준으로 합산합니다.",12,false,Style.MUTED);

    MaterialSummaryPanel(StateManager state,Runnable changed,BiConsumer<TradeItem,String> navigate){
        super(new BorderLayout(0,12));this.state=state;this.changed=changed;this.navigate=navigate;setBackground(Style.BG);
        JPanel titleRow=Style.panel(new BorderLayout(14,0),Style.BG);
        titleRow.add(summaryTitle,BorderLayout.WEST);
        JPanel skillFilter=Style.panel(new FlowLayout(FlowLayout.RIGHT,6,0),Style.BG);
        skillFilter.add(Style.label("생활 스킬",12,true,Style.MUTED));
        skills.setName("material-skill-filter");
        skills.setModel(new DefaultComboBoxModel<>(MaterialSkills.choices(state.items()).toArray(String[]::new)));
        skills.setFont(Style.font(13,false));
        skills.setToolTipText("최종 교역 재료의 제작 생활 스킬");
        skills.addActionListener(e->filter());
        skillFilter.add(skills);
        titleRow.add(skillFilter,BorderLayout.EAST);
        labels.add(titleRow,BorderLayout.NORTH);
        labels.add(description,BorderLayout.SOUTH);
        heading.add(labels,BorderLayout.WEST);
        filters.add(remainingOnly);filters.add(Style.label("검색",12,false,Style.MUTED));
        search.setFont(Style.font(13,false));filters.add(search);
        JButton copy=Style.button("부족 재료 복사",true);filters.add(copy);
        copy.addActionListener(e->copyRemaining());
        heading.add(filters,BorderLayout.EAST);add(heading,BorderLayout.NORTH);
        table.setName("material-summary");
        table.setFont(Style.font(13,false));table.setRowHeight(31);
        table.setGridColor(Style.LINE);table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);table.setRowSorter(sorter);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setFont(Style.font(13,true));
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setBackground(Style.PALE);table.getTableHeader().setForeground(Style.INK);
        table.getTableHeader().setPreferredSize(new Dimension(1,32));
        table.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        table.getColumnModel().getColumn(0).setPreferredWidth(480);
        table.getColumnModel().getColumn(0).setMinWidth(180);
        TableColumn acquiredCheck=table.getColumnModel().getColumn(4);
        acquiredCheck.setPreferredWidth(55);acquiredCheck.setMinWidth(52);acquiredCheck.setMaxWidth(65);
        table.putClientProperty("terminateEditOnFocusLost",true);
        for (int i = 1; i < 4; i++) {
            TableColumn column = table.getColumnModel().getColumn(i);
            column.setPreferredWidth(104);
            column.setMinWidth(86);
            column.setMaxWidth(160);
        }
        DefaultTableCellRenderer number=new DefaultTableCellRenderer(){
            @Override public Component getTableCellRendererComponent(JTable t,Object value,boolean selected,boolean focus,int row,int col){
                JLabel label=(JLabel)super.getTableCellRendererComponent(t,value,selected,focus,row,col);
                setHorizontalAlignment(RIGHT);setBorder(BorderFactory.createEmptyBorder(0,8,0,14));
                if(!selected) {setBackground(row%2==0?Style.WHITE:Style.BG);
                    setForeground(col==3 && (Integer)value>0?Style.GOLD:Style.INK);}
                return label;
            }
        };
        for(int i=1;i<4;i++) table.getColumnModel().getColumn(i).setCellRenderer(number);
        table.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer(){
            @Override public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int row,int col){
                Component c=super.getTableCellRendererComponent(t,v,selected,focus,row,col);
                setBorder(BorderFactory.createEmptyBorder(0,12,0,4));
                setToolTipText(MaterialSkills.skill(String.valueOf(v))+" · 클릭하면 교역품으로 이동");
                if(!selected){setBackground(row%2==0?Style.WHITE:Style.BG);setForeground(Style.TEAL);}return c;
            }
        });
        table.addMouseListener(new MouseAdapter(){
            @Override public void mouseClicked(MouseEvent e){
                if(!SwingUtilities.isLeftMouseButton(e)||e.getClickCount()!=1) return;
                int row=table.rowAtPoint(e.getPoint()),col=table.columnAtPoint(e.getPoint());
                if(row>=0 && col==0) navigateMaterial((String)table.getValueAt(row,0),e.getX(),e.getY());
            }
        });
        table.addMouseMotionListener(new MouseMotionAdapter(){
            @Override public void mouseMoved(MouseEvent e){
                table.setCursor(Cursor.getPredefinedCursor(table.rowAtPoint(e.getPoint())>=0&&table.columnAtPoint(e.getPoint())==0?Cursor.HAND_CURSOR:Cursor.DEFAULT_CURSOR));
            }
        });
        JScrollPane sc=new JScrollPane(table);sc.setColumnHeaderView(table.getTableHeader());sc.setBorder(BorderFactory.createLineBorder(Style.LINE));
        add(sc,BorderLayout.CENTER);remainingOnly.addActionListener(e->filter());
        search.getDocument().addDocumentListener(new DocumentListener(){
            public void insertUpdate(DocumentEvent e){filter();}
            public void removeUpdate(DocumentEvent e){filter();}
            public void changedUpdate(DocumentEvent e){filter();}
        });
        refresh();
    }
    void setCompact(boolean compact) {
        heading.removeAll();
        heading.add(labels, compact ? BorderLayout.NORTH : BorderLayout.WEST);
        heading.add(filters, compact ? BorderLayout.SOUTH : BorderLayout.EAST);
        ((FlowLayout) filters.getLayout()).setAlignment(compact ? FlowLayout.LEFT : FlowLayout.RIGHT);
        search.setColumns(compact ? 10 : 15);
    }

    void refresh(){
        summaryTitle.setText(state.planning()?state.preparationWeeks()+"주 × "+state.preparationPeople()+"명 준비 재료":"전체 필요 재료");
        description.setText((state.planning()?(state.excludeLowTiers()?"3~5티어 ":"1~5티어 ")+state.preparationWeeks()+"주 × "+state.preparationPeople()+"명 · 6티어 1주 × "+state.preparationPeople()+"명":"선택한 교환 수량 기준"+(state.excludeLowTiers()?" · 1·2티어 제외":""))+" · 재료 클릭으로 이동");
        model.rows=state.totals();model.fireTableDataChanged();filter();
    }
    private void filter(){
        String q=search.getText().trim().toLowerCase(Locale.ROOT);
        String category=(String)skills.getSelectedItem();
        sorter.setRowFilter(new RowFilter<>(){
            @Override public boolean include(Entry<? extends MaterialModel,? extends Integer> entry){
                return (!remainingOnly.isSelected()||((Integer)entry.getValue(3))>0)
                    && entry.getStringValue(0).toLowerCase(Locale.ROOT).contains(q)
                    && (category==null||MaterialSkills.ALL.equals(category)||MaterialSkills.skill(entry.getStringValue(0)).equals(category));
            }
        });
    }
    void navigateMaterial(String name,int x,int y) {
        var sources=state.materialSources(name);
        if(sources.size()==1) {navigate.accept(sources.get(0).item(),name);return;}
        if(sources.isEmpty()) return;
        JPopupMenu menu=sourceMenu(name);
        if(table.isShowing()) menu.show(table,x,y);
    }
    JPopupMenu sourceMenu(String name) {
        JPopupMenu menu=new JPopupMenu(name);
        for(var source:state.materialSources(name)) {
            TradeItem item=source.item();
            JMenuItem option=new JMenuItem(item.region()+" · T"+item.tier()+" · "+item.name()+"   "+source.acquired()+"/"+source.required()+"개");
            option.addActionListener(e->navigate.accept(item,name));
            menu.add(option);
        }
        return menu;
    }

    String remainingText(){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<table.getRowCount();i++){
            int r=table.convertRowIndexToModel(i);
            StateManager.MaterialTotal m=model.rows.get(r);
            if(m.remaining()>0)b.append(m.name()).append(' ').append(m.remaining()).append("개\n");
        }
        return b.toString();
    }
    private void copyRemaining(){
        String text=remainingText();
        try{
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text),null);
            JOptionPane.showMessageDialog(this,text.isEmpty()?"복사할 부족 재료가 없습니다.":"현재 필터 결과의 부족 재료를 복사했습니다.");
        }catch(IllegalStateException|HeadlessException e){JOptionPane.showMessageDialog(this,"클립보드를 사용할 수 없습니다.");}
    }
    private final class MaterialModel extends AbstractTableModel{
        List<StateManager.MaterialTotal> rows=List.of();
        String[] columns={"재료","필요 수량","확보 수량","부족 수량","확보"};
        public int getRowCount(){return rows.size();}
        public int getColumnCount(){return columns.length;}
        public String getColumnName(int i){return columns[i];}
        public Class<?> getColumnClass(int c){return c==0?String.class:c==4?Boolean.class:Integer.class;}
        public boolean isCellEditable(int row,int col){return col==4;}
        @Override public void setValueAt(Object value,int r,int c){
            if(c!=4||!(value instanceof Boolean done)) return;
            String name=rows.get(r).name();
            state.setMaterialChecked(name,done);
            changed.run();
        }
        public Object getValueAt(int r,int c){
            StateManager.MaterialTotal m=rows.get(r);
            return switch(c){case 0->m.name();case 1->m.required();case 2->m.acquired();case 3->m.remaining();default->m.remaining()==0;};
        }
    }
}
