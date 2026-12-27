package mabitrade;

import javax.swing.*;
import javax.swing.event.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.*;
import java.util.List;

final class MaterialSummaryPanel extends JPanel {
    private final StateManager state;
    private final JPanel heading = Style.panel(new BorderLayout(0, 5), Style.BG);
    private final JPanel labels = Style.panel(new BorderLayout(0, 5), Style.BG);
    private final JPanel filters = Style.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), Style.BG);
    private final MaterialModel model=new MaterialModel();
    private final JTable table=new JTable(model);
    private final TableRowSorter<MaterialModel> sorter=new TableRowSorter<>(model);
    private final JCheckBox remainingOnly=Style.check("미확보 재료만");
    private final JTextField search=new JTextField(15);

    MaterialSummaryPanel(StateManager state){
        super(new BorderLayout(0,12));this.state=state;setBackground(Style.BG);
        JPanel titleRow = Style.panel(new BorderLayout(8, 0), Style.BG);
        titleRow.add(Style.label("전체 필요 재료",20,true,Style.INK), BorderLayout.WEST);
        JButton plan = Style.button("여러 주 재료 계획", false);
        plan.addActionListener(e -> JOptionPane.showMessageDialog(this, new MaterialPlanPanel(state),
                "여러 주 재료 계획", JOptionPane.PLAIN_MESSAGE));
        titleRow.add(plan, BorderLayout.EAST);
        labels.add(titleRow, BorderLayout.NORTH);
        labels.add(Style.label("선택한 교환 수량을 기준으로 합산합니다.",12,false,Style.MUTED),BorderLayout.SOUTH);
        heading.add(labels,BorderLayout.WEST);
        filters.add(remainingOnly);filters.add(Style.label("검색",12,false,Style.MUTED));
        search.setFont(Style.font(13,false));filters.add(search);
        JButton copy=Style.button("부족 재료 복사",true);filters.add(copy);
        copy.addActionListener(e->copyRemaining());
        heading.add(filters,BorderLayout.EAST);add(heading,BorderLayout.NORTH);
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
                if(!selected){setBackground(row%2==0?Style.WHITE:Style.BG);setForeground(Style.INK);}return c;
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

    void refresh(){model.rows=state.totals();model.fireTableDataChanged();filter();}
    private void filter(){
        String q=search.getText().trim().toLowerCase(Locale.ROOT);
        sorter.setRowFilter(new RowFilter<>(){
            @Override public boolean include(Entry<? extends MaterialModel,? extends Integer> entry){
                return (!remainingOnly.isSelected()||((Integer)entry.getValue(3))>0)
                    && entry.getStringValue(0).toLowerCase(Locale.ROOT).contains(q);
            }
        });
    }
    private void copyRemaining(){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<table.getRowCount();i++){
            int r=table.convertRowIndexToModel(i);
            StateManager.MaterialTotal m=model.rows.get(r);
            if(m.remaining()>0)b.append(m.name()).append(' ').append(m.remaining()).append("개\n");
        }
        try{
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(b.toString()),null);
            JOptionPane.showMessageDialog(this,b.length()==0?"복사할 부족 재료가 없습니다.":"현재 검색 결과의 부족 재료를 복사했습니다.");
        }catch(IllegalStateException|HeadlessException e){JOptionPane.showMessageDialog(this,"클립보드를 사용할 수 없습니다.");}
    }
    private static final class MaterialModel extends AbstractTableModel{
        List<StateManager.MaterialTotal> rows=List.of();
        String[] columns={"재료","필요 수량","확보 수량","부족 수량"};
        public int getRowCount(){return rows.size();}
        public int getColumnCount(){return columns.length;}
        public String getColumnName(int i){return columns[i];}
        public Class<?> getColumnClass(int c){return c==0?String.class:Integer.class;}
        public Object getValueAt(int r,int c){
            StateManager.MaterialTotal m=rows.get(r);
            return switch(c){case 0->m.name();case 1->m.required();case 2->m.acquired();default->m.remaining();};
        }
    }
}
