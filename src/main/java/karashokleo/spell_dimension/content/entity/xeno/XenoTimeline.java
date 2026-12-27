package karashokleo.spell_dimension.content.entity.xeno;

public record XenoTimeline(int begin, int end, int impact, int firstActive, int lastActive)
{
    public static XenoTimeline standard(int ticks)
    {
        int impact = Math.round(ticks * .55f);
        return new XenoTimeline(Math.round(ticks * .25f), Math.round(ticks * .78f), impact, impact, impact);
    }

    public XenoTimeline trace()
    {
        return new XenoTimeline(begin, end, impact, begin, end);
    }

    public XenoTimeline wave(int ticks)
    {
        return new XenoTimeline(begin, end, impact, impact, impact + Math.min(15, ticks - 1 - impact));
    }

    public double waveFront(int age)
    {
        return Math.sqrt((age - impact + 1.) / (lastActive - impact + 1.));
    }

    public boolean active(int age)
    {
        return age >= firstActive && age <= lastActive;
    }

    public boolean valid(int ticks)
    {
        return begin > 0 && end > begin && end < ticks && impact > 0 && impact < ticks && firstActive > 0 && firstActive <= lastActive && lastActive < ticks;
    }
}
