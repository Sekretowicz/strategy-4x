# Превью городов собственной графики

Листы по стилям (европейский, восточноазиатский, ближневосточный, мезоамериканский, африканский, средиземноморский):
строки — эпохи (Ancient, Medieval, Industrial, Modern), столбцы — размеры (Small city, City, Metropolis). Рисует их
`assets.proc.CityArt`, тот же код, что и в игре; стен у городов нет, часть кварталов — фирменные здания культуры, а
современные башни получают культурный венец.

Пересобрать после правки `CityArt`:

```
mvn -q -pl assets -am test-compile
java -cp assets/target/classes:assets/target/test-classes dev.game4x.assets.proc.CityPreview docs/city-previews
```
