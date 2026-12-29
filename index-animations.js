/* The preview and launcher share the same animation engine and transforms. */
(function (global) {
  const labels = ["Камера","Фото","Карты","Музыка","Почта","Часы","Заметки","Книги","Файлы","Погода","Календарь","Настройки"];
  const symbols = ["◉","▧","◇","♫","✉","◷","≡","▤","▣","☀","▦","⚙"];
  const colors = ["#d34b6c","#d79b43","#278b84","#7250c6","#3478c4","#5264b1","#b7783d","#42876a","#354e81","#2b90bb","#ba5260","#667085"];
  const pages = Array.from({length:4},(_,page)=>({
    name:["Главная","Работа","Отдых","Утилиты"][page],
    apps:Array.from({length:12},(_,i)=>{
      const ix=(i+page*3)%labels.length;
      return {label:labels[ix], icon:symbols[ix], color:colors[ix],packageName:`demo.${page}.${i}`};
    })
  }));
  global.IndexPreviewEngine = {
    createPreview(type, options) {
      return global.LauncherCore.createAnimationController(type, {...options,pages});
    }
  };
})(window);
