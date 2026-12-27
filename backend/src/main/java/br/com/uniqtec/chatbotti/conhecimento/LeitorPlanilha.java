package br.com.uniqtec.chatbotti.conhecimento;

import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;

final class LeitorPlanilha {
    private static final String ABA = "Problemas e Soluções";
    private LeitorPlanilha() {}

    static List<Problema> ler(InputStream entrada) throws IOException {
        try (Workbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(entrada)) {
            Sheet aba = workbook.getSheet(ABA);
            if (aba == null) throw new IllegalArgumentException("Aba obrigatória ausente: " + ABA);
            DataFormatter formatter = new DataFormatter(Locale.forLanguageTag("pt-BR"));
            String[] cabecalho = {"ID", "Categoria", "Problema", "Solução"};
            for (int i=0; i<cabecalho.length; i++) {
                if (!cabecalho[i].equals(valor(aba.getRow(0),i,formatter).strip()))
                    throw new IllegalArgumentException("Cabeçalho inválido na coluna "+(i+1));
            }
            Set<Long> ids = new HashSet<>();
            Set<String> descricoes = new HashSet<>();
            List<Problema> problemas = new ArrayList<>();
            for (int i=1; i<=aba.getLastRowNum(); i++) {
                Row row = aba.getRow(i);
                String id = valor(row,0,formatter).strip();
                String categoria = valor(row,1,formatter);
                String descricao = valor(row,2,formatter);
                String solucao = valor(row,3,formatter);
                if (id.isBlank() && categoria.isBlank() && descricao.isBlank() && solucao.isBlank()) continue;
                if (id.isBlank() || categoria.isBlank() || descricao.isBlank() || solucao.isBlank())
                    throw new IllegalArgumentException("Campo obrigatório vazio na linha "+(i+1));
                if (!id.matches("[1-9][0-9]*") || categoria.length()>150 || !descricoes.add(descricao.strip()))
                    throw new IllegalArgumentException("Dados inválidos ou duplicados na linha "+(i+1));
                long origem = Long.parseLong(id);
                if (origem<=0 || !ids.add(origem)) throw new IllegalArgumentException("ID inválido ou duplicado: "+origem);
                problemas.add(new Problema(origem,categoria,descricao,solucao));
            }
            if (problemas.isEmpty()) throw new IllegalArgumentException("Planilha sem registros");
            return List.copyOf(problemas);
        }
    }

    private static String valor(Row row, int coluna, DataFormatter formatter) {
        if (row==null) return "";
        Cell cell = row.getCell(coluna, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell==null) return "";
        if (cell.getCellType()==CellType.FORMULA) throw new IllegalArgumentException("Fórmula não permitida na linha "+(row.getRowNum()+1));
        if (cell.getCellType()==CellType.STRING) return cell.getStringCellValue();
        if (coluna==0 && cell.getCellType()==CellType.NUMERIC) {
            double n=cell.getNumericCellValue();
            if (n==Math.rint(n) && n>0 && n<1e15) return Long.toString((long)n);
        }
        throw new IllegalArgumentException("Tipo inválido");
    }
}
