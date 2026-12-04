module cz.jbenak.zapperdbmanager {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.prefs;
    requires java.net.http;
    requires java.sql;
    requires java.xml;

    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.materialdesign2;
    requires MaterialFX;
    requires org.xerial.sqlitejdbc;
    requires com.fasterxml.jackson.databind;
    requires static lombok;

    opens cz.jbenak.zapperdbmanager to javafx.fxml;
    opens cz.jbenak.zapperdbmanager.ui to javafx.fxml;
    exports cz.jbenak.zapperdbmanager;
}
