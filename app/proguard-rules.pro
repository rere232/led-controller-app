# Règles R8 propres à LED Libre (les bibliothèques apportent les leurs).

# Les noms d'enums sont enregistrés (DataStore, Room, JSON des sauvegardes) : ils doivent rester stables.
-keepclassmembers enum fr.ledlibre.** { *; }

# kotlinx.serialization : routes de navigation typées, sauvegardes, effets, horaires.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class fr.ledlibre.** {
    *** Companion;
}
-keepclasseswithmembers class fr.ledlibre.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class fr.ledlibre.**$$serializer { *; }

# Messages de plantage lisibles sans révéler plus que nécessaire.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
