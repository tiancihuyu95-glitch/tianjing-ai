import SwiftUI
import shared

struct ContentView: View {

    var body: some View {
        KuiklyRenderViewPage(
            pageName: "home",
            data: [HomePageKt.HOME_TAB_KEY: HomeTab.models.name]
        ).ignoresSafeArea()
    }
}

struct ContentView_Previews: PreviewProvider {
    static var previews: some View {
        ContentView()
    }
}
