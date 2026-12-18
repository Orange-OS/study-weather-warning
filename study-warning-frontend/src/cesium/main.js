import { createApp } from 'vue'
import '../styles/fonts.css'
import 'cesium/Build/Cesium/Widgets/widgets.css'
import './cesium.css'
import CesiumWeatherPage from './CesiumWeatherPage.vue'

createApp(CesiumWeatherPage).mount('#app')
