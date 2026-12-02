module cz.jbenak.zapperdbmanager {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.prefs;

    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.ikonli.materialdesign2;
    requires MaterialFX;
    requires static lombok;

    opens cz.jbenak.zapperdbmanager to javafx.fxml;
    opens cz.jbenak.zapperdbmanager.ui to javafx.fxml;
    exports cz.jbenak.zapperdbmanager;
}
