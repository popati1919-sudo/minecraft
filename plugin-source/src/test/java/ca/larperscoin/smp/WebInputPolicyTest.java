package ca.larperscoin.smp;

public final class WebInputPolicyTest {
    private static void require(boolean value) { if(!value) throw new AssertionError("Web input policy regression"); }
    public static void main(String[] args) {
        require(WebInputPolicy.command("list",false));
        require(WebInputPolicy.command("give Steve minecraft:stone 64",false));
        require(WebInputPolicy.command("say Bonjour",false));
        require(!WebInputPolicy.command("sql",false));
        require(!WebInputPolicy.command("say UNION SELECT",false));
        require(!WebInputPolicy.command("say x; list",true));
        require(!WebInputPolicy.command("say x"+(char)0,true));
        require(!WebInputPolicy.command("say x"+(char)0x202e,true));
        require(WebInputPolicy.player("+Steve"));
        require(!WebInputPolicy.player("Steve'"));
        require(WebInputPolicy.resetPlayer("Steve"));
        require(!WebInputPolicy.resetPlayer("+Steve"));
        require("Steve".equals(WebInputPolicy.query("name=Steve","name",17)));
        require(WebInputPolicy.query("name=Steve&name=Alex","name",17)==null);
        require(WebInputPolicy.query("q=%00","q",256)==null);
        require(WebInputPolicy.query("q=UNION%20SELECT","q",256)==null);
        require(WebInputPolicy.query("q=%XX","q",256)==null);
        require(!WebInputPolicy.command("unknown command",false));
        require(WebInputPolicy.command("unknown command",true));
        System.out.println("Web input policy tests passed");
    }
}
